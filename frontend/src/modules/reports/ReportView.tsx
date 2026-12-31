import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowLeft, ArrowUp, Columns3, Download, Save, X } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonFilter } from './PersonFilter'

type Info = components['schemas']['ReportInfo']
type Saved = components['schemas']['SavedReport']
const SIZE = 25

/** The query string that both the table and the file use, so what you see is what you download. */
function query(filters: Record<string, string>, columns: string[], sort: string, dir: string) {
  const params = new URLSearchParams()
  Object.entries(filters).forEach(([name, value]) => value && params.set(`f.${name}`, value))
  if (columns.length) params.set('columns', columns.join(','))
  if (sort) {
    params.set('sort', sort)
    params.set('dir', dir)
  }
  return params
}

/** One report: its rows, with the filters, columns, saved views and downloads that go with it. */
export function ReportView({ info }: { info: Info }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings().data
  const [filters, setFilters] = useState<Record<string, string>>({})
  const [columns, setColumns] = useState<string[]>(info.columns.filter((c) => c.byDefault).map((c) => c.key))
  const [sort, setSort] = useState('')
  const [dir, setDir] = useState<'asc' | 'desc'>('asc')
  const [page, setPage] = useState(0)
  const [name, setName] = useState('')
  const filled = Object.fromEntries(Object.entries(filters).filter(([, value]) => value))

  const result = useQuery({
    queryKey: ['reports', info.code, 'run', filled, columns, sort, dir, page],
    queryFn: async () => {
      const params = query(filled, columns, sort, dir)
      params.set('page', String(page))
      params.set('size', String(SIZE))
      const response = await fetch(`/api/v1/reports/${info.code}/run?${params}`)
      if (!response.ok) throw new Error('report')
      return (await response.json()) as components['schemas']['ReportResult']
    },
    placeholderData: (previous) => previous,
  })
  const saved = useQuery({
    queryKey: ['reports', info.code, 'saved'],
    queryFn: async () => (await api.GET('/api/v1/reports/{code}/saved', { params: { path: { code: info.code } } })).data ?? [],
  })
  const refreshSaved = () => queryClient.invalidateQueries({ queryKey: ['reports', info.code, 'saved'] })
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/reports/{code}/saved', {
        params: { path: { code: info.code } },
        body: { name, filters: filled, columns },
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
    },
    onSuccess: async () => {
      setName('')
      toast.success(t('reports.savedOk'))
      await refreshSaved()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      await api.DELETE('/api/v1/reports/saved/{id}', { params: { path: { id } } })
    },
    onSuccess: refreshSaved,
  })

  const apply = (entry: Saved) => {
    setFilters(entry.filters)
    setColumns(entry.columns.length ? entry.columns : info.columns.filter((c) => c.byDefault).map((c) => c.key))
    setPage(0)
  }
  const move = (key: string, by: number) =>
    setColumns((previous) => {
      const next = [...previous]
      const at = next.indexOf(key)
      next.splice(at, 1)
      next.splice(at + by, 0, key)
      return next
    })
  const toggle = (key: string, on: boolean) => {
    setColumns((previous) => (on ? [...previous, key] : previous.filter((k) => k !== key)))
    setPage(0)
  }
  const file = (format: 'xlsx' | 'csv') => {
    const params = query(filled, columns, sort, dir)
    params.set('format', format)
    return `/api/v1/reports/${info.code}/export?${params}`
  }
  const show = (value: unknown, type: string) => {
    if (value === null || value === undefined || value === '') return ''
    if (type === 'DATETIME') {
      const date = new Date(String(value))
      return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
    }
    if (type === 'DATE') return formatDate(new Date(`${String(value)}T00:00:00`), settings?.dateFormat ?? 'DAY_MONTH_YEAR')
    if (type === 'YES_NO') return value ? t('reports.yes') : t('reports.no')
    return String(value)
  }
  const label = (key: string, fallback: string) => t(`reports.col.${info.code}.${key}`, fallback)
  const filterLabel = (name: string, fallback: string) => t(`reports.filter.${info.code}.${name}`, fallback)
  const pages = Math.max(1, Math.ceil((result.data?.total ?? 0) / SIZE))
  const left = info.columns.filter((c) => !columns.includes(c.key))
  const end = (type: string) => (type === 'NUMBER' ? 'text-end' : 'text-start')
  // The first column stays in sight while a wide report is scrolled sideways (not on a phone, where it would take half the screen).
  const pinned = 'sm:first:sticky sm:first:start-0 sm:first:border-e'

  return (
    <>
      <div className="flex flex-col gap-3">
        <Link to="/reports" className="inline-flex w-fit items-center gap-1.5 text-sm font-medium text-muted-foreground hover:text-foreground">
          <ArrowLeft aria-hidden className="size-4 rtl:rotate-180" />
          {t('reports.all')}
        </Link>
        <PageHeader
          title={t(`reports.def.${info.code}`, info.label)}
          description={t(`reports.note.${info.code}`, '')}
          action={
            <div className="flex flex-wrap gap-2">
              <Button asChild variant="outline">
                <a href={file('csv')} download>
                  <Download aria-hidden />
                  {t('reports.exportCsv')}
                </a>
              </Button>
              <Button asChild>
                <a href={file('xlsx')} download>
                  <Download aria-hidden />
                  {t('reports.exportExcel')}
                </a>
              </Button>
            </div>
          }
        />
      </div>
      <Card className="gap-0 overflow-hidden py-0">
        {info.filters.length > 0 && (
          <div role="group" aria-label={t('reports.filters')} className="grid items-end gap-3 p-4 sm:grid-cols-2 sm:p-5 lg:grid-cols-4">
            {info.filters.map((filter) =>
              filter.type === 'SELECT' ? (
                <SelectField
                  key={filter.name}
                  label={filterLabel(filter.name, filter.label)}
                  value={filters[filter.name] ?? ''}
                  onChange={(e) => {
                    setFilters({ ...filters, [filter.name]: e.target.value })
                    setPage(0)
                  }}
                >
                  <option value="">{t('reports.any')}</option>
                  {filter.options.map((option) => (
                    <option key={option.value} value={option.value}>
                      {t(`reports.option.${option.value}`, option.label)}
                    </option>
                  ))}
                </SelectField>
              ) : filter.type === 'PERSON' ? (
                <PersonFilter
                  key={filter.name}
                  label={filterLabel(filter.name, filter.label)}
                  value={filters[filter.name] ?? ''}
                  onChange={(id) => {
                    setFilters((previous) => ({ ...previous, [filter.name]: id }))
                    setPage(0)
                  }}
                />
              ) : (
                <Field
                  key={filter.name}
                  label={filterLabel(filter.name, filter.label)}
                  type={filter.type === 'DATE' ? 'date' : 'text'}
                  value={filters[filter.name] ?? ''}
                  onChange={(e) => {
                    setFilters({ ...filters, [filter.name]: e.target.value })
                    setPage(0)
                  }}
                />
              ),
            )}
          </div>
        )}
        <details className="border-t first:border-t-0">
          <summary className="flex cursor-pointer items-center gap-2.5 px-4 py-3 text-sm font-semibold transition-colors hover:bg-accent/40 sm:px-5">
            <Columns3 aria-hidden className="size-4 text-primary" />
            {t('reports.columns')}
            <span className="ms-auto shrink-0 font-normal whitespace-nowrap text-muted-foreground tabular-nums sm:ms-0">{t('reports.columnsOf', { shown: columns.length, all: info.columns.length })}</span>
          </summary>
          <div className="grid items-start gap-5 border-t bg-muted/60 p-4 sm:p-5 md:grid-cols-2">
            <section>
              <h3 className="mb-2 text-sm font-semibold">{t('reports.shown')}</h3>
              <ul className="divide-y rounded-lg border bg-card">
                {columns.map((key, index) => {
                  const column = info.columns.find((c) => c.key === key)
                  if (!column) return null
                  return (
                    <li key={key} className="flex items-center gap-1 py-1 ps-3 pe-1 text-sm">
                      <label className="flex min-w-0 flex-1 items-center gap-2.5">
                        <input type="checkbox" checked disabled={columns.length === 1} onChange={() => toggle(key, false)} />
                        {label(key, column.label)}
                      </label>
                      <Button type="button" variant="ghost" size="icon-sm" aria-label={t('reports.up', { name: label(key, column.label) })} disabled={index === 0} onClick={() => move(key, -1)}>
                        <ArrowUp />
                      </Button>
                      <Button type="button" variant="ghost" size="icon-sm" aria-label={t('reports.down', { name: label(key, column.label) })} disabled={index === columns.length - 1} onClick={() => move(key, 1)}>
                        <ArrowDown />
                      </Button>
                    </li>
                  )
                })}
              </ul>
            </section>
            {left.length > 0 && (
              <section>
                <h3 className="mb-2 text-sm font-semibold">{t('reports.notShown')}</h3>
                <ul className="divide-y rounded-lg border bg-card">
                  {left.map((column) => (
                    <li key={column.key} className="text-sm">
                      <label className="flex min-h-10 items-center gap-2.5 px-3 py-1">
                        <input type="checkbox" checked={false} onChange={() => toggle(column.key, true)} />
                        {label(column.key, column.label)}
                      </label>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </div>
        </details>
        <div className="flex flex-col gap-4 border-t p-4 sm:flex-row sm:flex-wrap sm:gap-x-8 sm:px-5">
          <form
            noValidate
            className="flex items-end gap-2"
            onSubmit={(event) => {
              event.preventDefault()
              if (name.trim() && !save.isPending) save.mutate()
            }}
          >
            <div className="min-w-0 flex-1 sm:w-64 sm:flex-none">
              <Field label={t('reports.saveAs')} value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
            </div>
            <Button variant="outline" className="h-10" disabled={!name.trim() || save.isPending}>
              <Save aria-hidden />
              {t('reports.save')}
            </Button>
          </form>
          {saved.data && saved.data.length > 0 && (
            <div className="flex min-w-0 flex-col gap-2">
              <h2 className="font-sans text-sm font-medium">{t('reports.mySaved')}</h2>
              <ul className="flex flex-wrap gap-2" aria-label={t('reports.mySaved')}>
                {saved.data.map((entry) => (
                  <li key={entry.id} className="flex items-center rounded-full border border-input bg-background text-sm font-medium transition-colors hover:border-primary/50">
                    <button type="button" className="rounded-s-full py-1.5 ps-3.5 pe-1 outline-none focus-visible:ring-2 focus-visible:ring-ring" onClick={() => apply(entry)}>
                      {entry.name}
                    </button>
                    <Button type="button" variant="ghost" size="icon-xs" className="me-1.5 rounded-full" aria-label={t('reports.removeSaved', { name: entry.name })} onClick={() => remove.mutate(entry.id)}>
                      <X />
                    </Button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      </Card>

      {result.isPending && <Skeleton className="h-40 w-full" />}
      {result.isError && <p role="alert">{t('error.unknown')}</p>}
      {result.data && (
        <Card className="gap-0 overflow-hidden py-0">
          <p className="border-b px-4 py-3 text-sm font-medium sm:px-5" role="status">
            {t('reports.count', { count: result.data.total })}
            {result.data.cutOff && ` ${t('reports.cutOff')}`}
          </p>
          <div className="overflow-x-auto">
            <table className="w-full border-separate border-spacing-0 text-sm">
              <thead>
                <tr>
                  {result.data.columns.map((column) => (
                    <th
                      key={column.key}
                      scope="col"
                      className={`border-b bg-muted px-4 py-2.5 text-xs font-semibold whitespace-nowrap text-muted-foreground sm:first:ps-5 ${end(column.type)} ${pinned}`}
                      aria-sort={sort === column.key ? (dir === 'asc' ? 'ascending' : 'descending') : undefined}
                    >
                      <button
                        type="button"
                        className={`inline-flex items-center gap-1 rounded outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring ${sort === column.key ? 'text-foreground' : ''}`}
                        onClick={() => {
                          setDir(sort === column.key && dir === 'asc' ? 'desc' : 'asc')
                          setSort(column.key)
                          setPage(0)
                        }}
                      >
                        {label(column.key, column.label)}
                        {sort === column.key && (dir === 'asc' ? <ArrowUp className="size-3" aria-hidden /> : <ArrowDown className="size-3" aria-hidden />)}
                      </button>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {result.data.rows.length === 0 && (
                  <tr>
                    <td colSpan={result.data.columns.length} className="px-4 py-10 text-center text-muted-foreground">
                      {t('reports.none')}
                    </td>
                  </tr>
                )}
                {result.data.rows.map((row, index) => (
                  <tr key={index} className="group">
                    {row.map((value, c) => (
                      <td
                        key={c}
                        className={`border-b bg-card px-4 py-3 whitespace-nowrap tabular-nums transition-colors group-last:border-b-0 group-hover:bg-muted sm:first:ps-5 first:font-medium ${end(result.data.columns[c].type)} ${pinned}`}
                      >
                        {show(value, result.data.columns[c].type)}
                      </td>
                    ))}
                  </tr>
                ))}
                {result.data.totalRow && (
                  <tr className="font-semibold" data-testid="report-total">
                    {result.data.totalRow.map((value, c) => (
                      <td key={c} className={`border-t-2 bg-muted px-4 py-3 whitespace-nowrap tabular-nums sm:first:ps-5 ${end(result.data.columns[c].type)} ${pinned}`}>
                        {c === 0 && value === 'Total' ? t('reports.totalLine') : show(value, result.data.columns[c].type)}
                      </td>
                    ))}
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <Pager page={page} pages={pages} onPage={setPage} />
        </Card>
      )}
    </>
  )
}
