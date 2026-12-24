import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, ChartColumn, Download, Save, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { EmptyState } from '../../components/EmptyState'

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

function Report({ info }: { info: Info }) {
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

  return (
    <div className="flex flex-col gap-4">
      <Card className="gap-4 p-4 sm:p-5">
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('reports.filters')}</h2>
        <div className="grid items-end gap-3 sm:grid-cols-2 lg:grid-cols-4">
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
        <details>
          <summary className="cursor-pointer text-sm font-medium">{t('reports.columns')}</summary>
          <ul className="mt-2 flex flex-col gap-1">
            {columns.map((key, index) => {
              const column = info.columns.find((c) => c.key === key)
              if (!column) return null
              return (
                <li key={key} className="flex items-center gap-2 text-sm">
                  <label className="flex flex-1 items-center gap-2">
                    <input type="checkbox" checked disabled={columns.length === 1} onChange={() => toggle(key, false)} />
                    {label(key, column.label)}
                  </label>
                  <Button type="button" variant="ghost" size="icon" aria-label={t('reports.up', { name: label(key, column.label) })} disabled={index === 0} onClick={() => move(key, -1)}>
                    <ArrowUp />
                  </Button>
                  <Button type="button" variant="ghost" size="icon" aria-label={t('reports.down', { name: label(key, column.label) })} disabled={index === columns.length - 1} onClick={() => move(key, 1)}>
                    <ArrowDown />
                  </Button>
                </li>
              )
            })}
            {info.columns.filter((c) => !columns.includes(c.key)).map((column) => (
              <li key={column.key} className="text-sm">
                <label className="flex items-center gap-2">
                  <input type="checkbox" checked={false} onChange={() => toggle(column.key, true)} />
                  {label(column.key, column.label)}
                </label>
              </li>
            ))}
          </ul>
        </details>
        <div className="flex flex-wrap items-center gap-2">
          <Button asChild variant="outline">
            <a href={file('xlsx')} download>
              <Download aria-hidden />
              {t('reports.exportExcel')}
            </a>
          </Button>
          <Button asChild variant="outline">
            <a href={file('csv')} download>
              <Download aria-hidden />
              {t('reports.exportCsv')}
            </a>
          </Button>
        </div>
        <div className="flex flex-wrap items-end gap-2 border-t pt-3">
          <div className="min-w-48 flex-1">
            <Field label={t('reports.saveAs')} value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
          </div>
          <Button type="button" variant="outline" disabled={!name.trim() || save.isPending} onClick={() => save.mutate()}>
            <Save aria-hidden />
            {t('reports.save')}
          </Button>
        </div>
        {saved.data && saved.data.length > 0 && (
          <ul className="flex flex-wrap gap-2" aria-label={t('reports.mySaved')}>
            {saved.data.map((entry) => (
              <li key={entry.id} className="flex items-center rounded-lg border bg-background ps-3 text-sm font-medium">
                <button type="button" className="py-1" onClick={() => apply(entry)}>
                  {entry.name}
                </button>
                <Button type="button" variant="ghost" size="icon" aria-label={t('reports.removeSaved', { name: entry.name })} onClick={() => remove.mutate(entry.id)}>
                  <Trash2 />
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Card>

      {result.isPending && <Skeleton className="h-40 w-full" />}
      {result.isError && <p role="alert">{t('error.unknown')}</p>}
      {result.data && (
        <>
          <p className="text-sm text-muted-foreground" role="status">
            {t('reports.count', { count: result.data.total })}
            {result.data.cutOff && ` ${t('reports.cutOff')}`}
          </p>
          <div className="overflow-x-auto rounded-xl border bg-card shadow-[0_1px_2px_oklch(0.27_0.04_200/0.05)]">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b bg-muted text-start">
                  {result.data.columns.map((column) => (
                    <th key={column.key} scope="col" className="px-4 py-3 text-start text-xs font-semibold whitespace-nowrap text-muted-foreground" aria-sort={sort === column.key ? (dir === 'asc' ? 'ascending' : 'descending') : undefined}>
                      <button
                        type="button"
                        className="inline-flex items-center gap-1"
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
                    <td colSpan={result.data.columns.length} className="px-3 py-6 text-center text-muted-foreground">
                      {t('reports.none')}
                    </td>
                  </tr>
                )}
                {result.data.rows.map((row, index) => (
                  <tr key={index} className="border-b transition-colors last:border-0 hover:bg-accent/40">
                    {row.map((value, c) => (
                      <td key={c} className={`px-4 py-3 whitespace-nowrap ${result.data.columns[c].type === 'NUMBER' ? 'text-end tabular-nums' : ''}`}>
                        {show(value, result.data.columns[c].type)}
                      </td>
                    ))}
                  </tr>
                ))}
                {result.data.totalRow && (
                  <tr className="border-t-2 bg-muted font-semibold" data-testid="report-total">
                    {result.data.totalRow.map((value, c) => (
                      <td key={c} className={`px-4 py-3 whitespace-nowrap ${result.data.columns[c].type === 'NUMBER' ? 'text-end tabular-nums' : ''}`}>
                        {c === 0 && value === 'Total' ? t('reports.totalLine') : show(value, result.data.columns[c].type)}
                      </td>
                    ))}
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          {pages > 1 && (
            <div className="flex items-center justify-between text-sm">
              <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>
                {t('platform.previous')}
              </Button>
              <span>{t('platform.pageOf', { page: page + 1, pages })}</span>
              <Button variant="outline" size="sm" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
                {t('platform.next')}
              </Button>
            </div>
          )}
        </>
      )}
    </div>
  )
}

export function ReportsPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { code } = useParams()
  const reports = useQuery({
    queryKey: ['reports', 'list'],
    queryFn: async () => (await api.GET('/api/v1/reports')).data ?? [],
  })
  const current = reports.data?.find((r) => r.code === code) ?? reports.data?.[0]
  return (
    <>
      <PageHeader title={t('reports.title')} description={t('reports.about')} />
      {reports.isPending && <Skeleton className="h-24 w-full" />}
      {reports.data && reports.data.length === 0 && <EmptyState icon={ChartColumn}>{t('reports.noneAllowed')}</EmptyState>}
      {current && (
        <>
          <div className="max-w-md">
            <SelectField label={t('reports.choose')} value={current.code} onChange={(e) => navigate(`/reports/${e.target.value}`)}>
              {reports.data?.map((report) => (
                <option key={report.code} value={report.code}>
                  {t(`reports.def.${report.code}`, report.label)}
                </option>
              ))}
            </SelectField>
          </div>
          {/* A new key starts each report with its own filters and columns. */}
          <Report key={current.code} info={current} />
        </>
      )}
    </>
  )
}
