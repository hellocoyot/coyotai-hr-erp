import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ChevronRight, Plus, Search, SlidersHorizontal, Users } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { EmptyState } from '../../components/EmptyState'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { ExportButton } from '../dataio/ExportButton'
import { ImportButton } from '../dataio/ImportButton'
import { useCan } from '../tenancy/useCompanies'
import { Avatar } from './Avatar'
import { STATUSES } from './jobValues'
import { useJobChoices } from './useJobChoices'
import { EmployeeForm } from './EmployeeForm'
import { BulkShift } from '../attendance/ShiftCard'
import { BulkInvite } from './BulkInvite'
import { Badge } from '@/components/ui/badge'

const SIGN_INS = ['NONE', 'INVITED', 'ACTIVE', 'REMOVED'] as const

const SIZE = 25

/** The columns on a wide screen, shared by the headings and the lines. */
const COLUMNS = 'gap-x-5 lg:grid-cols-[minmax(0,1.3fr)_minmax(0,1.2fr)_minmax(0,1fr)_6rem_8.5rem]'

const DOTS: Record<(typeof SIGN_INS)[number], string> = { ACTIVE: 'bg-success', INVITED: 'bg-warning', NONE: 'bg-input', REMOVED: 'bg-danger' }

/** People → Employees: one list with search and filters on top; tick people to give a shift or invite them. */
export function EmployeesPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const canCreate = useCan('employee.create')
  const canInvite = useCan('members.manage')
  const canShift = useCan('attendance.assign')
  const canSelect = canInvite || canShift
  const [typed, setTyped] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [department, setDepartment] = useState('')
  const [branch, setBranch] = useState('')
  const [status, setStatus] = useState('')
  const [signIn, setSignIn] = useState('')
  const [selected, setSelected] = useState<string[]>([])
  const choices = useJobChoices()
  const [adding, setAdding] = useState(false)
  const [filtering, setFiltering] = useState(false)
  // Wait for a pause in typing before asking the server.
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(typed.trim())
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [typed])
  const list = useQuery({
    queryKey: ['employees', 'list', search, department, branch, status, signIn, page],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: search || undefined, department: department || undefined, branch: branch || undefined, status: (status || undefined) as (typeof STATUSES)[number] | undefined, signIn: (signIn || undefined) as (typeof SIGN_INS)[number] | undefined, page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
    placeholderData: keepPreviousData,
  })
  const pages = list.data ? Math.max(1, Math.ceil(list.data.total / SIZE)) : 1

  const filters = { department: department || undefined, branch: branch || undefined, status: (status || undefined) as (typeof STATUSES)[number] | undefined, signIn: (signIn || undefined) as (typeof SIGN_INS)[number] | undefined }
  const used = Object.values(filters).filter(Boolean).length
  /** A changed filter shows other people, so the page and the ticks start again. */
  const choose = (set: (value: string) => void) => (event: React.ChangeEvent<HTMLSelectElement>) => {
    set(event.target.value)
    setPage(0)
    setSelected([])
  }
  const here = list.data?.items.map((e) => e.id) ?? []

  return (
    <>
      <PageHeader
        title={t('employees.title')}
        description={t('employees.subtitle')}
        action={
          <div className="flex flex-wrap gap-2 max-sm:w-full max-sm:*:flex-1">
            <ExportButton report="employees" permission="employee.view" filters={{ search, department, branch, status }} />
            <ImportButton kind="employees" label={t('employees.title')} permission="employee.create" refresh={['employees']} />
            {canCreate && (
              <Button className="max-sm:order-first max-sm:basis-full!" onClick={() => setAdding(true)}>
                <Plus aria-hidden />
                {t('employees.add')}
              </Button>
            )}
          </div>
        }
      />
      <Card className="gap-0 overflow-hidden py-0">
        <div className="grid items-end gap-3 border-b p-4 sm:grid-cols-4 sm:p-5 xl:grid-cols-[minmax(16rem,1fr)_repeat(4,minmax(0,10.5rem))]">
          <div className="flex gap-2 sm:col-span-4 xl:col-span-1">
            <div className="relative flex-1">
              <Search aria-hidden className="pointer-events-none absolute start-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input
                type="search"
                className="ps-9"
                aria-label={t('employees.search')}
                placeholder={t('employees.search')}
                value={typed}
                onChange={(event) => setTyped(event.target.value)}
              />
            </div>
            {/* On a phone the filters wait behind a button, so the people come first. */}
            {choices.isSuccess && (
              <Button variant="outline" className="h-10 sm:hidden" aria-expanded={filtering} onClick={() => setFiltering(!filtering)}>
                <SlidersHorizontal aria-hidden />
                {used > 0 ? t('employees.filters.showCount', { count: used }) : t('employees.filters.show')}
              </Button>
            )}
          </div>
          {choices.isSuccess && (
            <div className={`grid-cols-2 gap-3 sm:contents ${filtering ? 'grid' : 'max-sm:hidden'}`}>
              <SelectField label={t('employees.filters.department')} value={department} onChange={choose(setDepartment)}>
                <option value="">{t('employees.filters.all')}</option>
                {choices.data.departments.map((d) => (
                  <option key={d.id} value={d.id}>{d.name}</option>
                ))}
              </SelectField>
              <SelectField label={t('employees.filters.branch')} value={branch} onChange={choose(setBranch)}>
                <option value="">{t('employees.filters.all')}</option>
                {choices.data.branches.map((b) => (
                  <option key={b.id} value={b.id}>{b.name}</option>
                ))}
              </SelectField>
              <SelectField label={t('employees.filters.status')} value={status} onChange={choose(setStatus)}>
                <option value="">{t('employees.filters.all')}</option>
                {STATUSES.map((s) => (
                  <option key={s} value={s}>{t(`employees.job.statuses.${s}`)}</option>
                ))}
              </SelectField>
              <SelectField label={t('employees.filters.signIn')} value={signIn} onChange={choose(setSignIn)}>
                <option value="">{t('employees.filters.all')}</option>
                {SIGN_INS.map((s) => (
                  <option key={s} value={s}>{t(`employees.signIn.states.${s}`)}</option>
                ))}
              </SelectField>
            </div>
          )}
        </div>
        {/* Hidden rather than removed when nobody is shown: inviting everyone can empty a filtered list, and its result must stay readable. */}
        {canSelect && list.isSuccess && (
          <div className={`${list.data.total > 0 ? 'flex' : 'hidden'} min-h-14 flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b px-4 py-2.5 sm:px-5`}>
            <label className="flex w-fit items-center gap-3 text-sm font-medium">
              <input
                type="checkbox"
                className="size-4"
                checked={here.length > 0 && here.every((id) => selected.includes(id))}
                onChange={(event) => setSelected(event.target.checked ? [...new Set([...selected, ...here])] : selected.filter((id) => !here.includes(id)))}
              />
              {t('employees.signIn.bulk.selectPage')}
            </label>
            {canInvite && <BulkInvite people={{ filters: { q: search, ...filters }, total: list.data.total }} done={() => setSelected([])} />}
          </div>
        )}
        {list.isPending && (
          <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2 p-4 sm:p-5">
            {[1, 2, 3].map((row) => (
              <Skeleton key={row} className="h-14 w-full" />
            ))}
          </div>
        )}
        {list.isError && <p role="alert" className="p-5">{t('error.unknown')}</p>}
        {list.isSuccess && list.data.items.length === 0 && (
          <div className="p-5">
            <EmptyState icon={Users}>{t(search || used > 0 ? 'employees.noMatch' : 'employees.empty')}</EmptyState>
          </div>
        )}
        {list.isSuccess && list.data.items.length > 0 && (
          <>
            <div aria-hidden className={`hidden border-b bg-muted/70 py-2.5 pe-12 text-xs font-semibold text-muted-foreground lg:grid ${COLUMNS} ${canSelect ? 'ps-[3.25rem]' : 'ps-5'}`}>
              <span>{t('employees.columns.name')}</span>
              <span>{t('employees.columns.job')}</span>
              <span>{t('employees.filters.branch')}</span>
              <span>{t('employees.filters.status')}</span>
              <span>{t('employees.filters.signIn')}</span>
            </div>
            <ul aria-label={t('employees.title')} className="divide-y">
              {list.data.items.map((e) => (
                <li key={e.id} className={`group flex items-center transition-colors focus-within:bg-accent/50 hover:bg-accent/50 ${selected.includes(e.id) ? 'bg-accent/60' : ''}`}>
                  {canSelect && (
                    // The label makes the whole start of the line a place to tick, which is easier on a phone.
                    <label className="flex cursor-pointer items-center self-stretch ps-4 pe-0 sm:ps-5">
                      <input
                        type="checkbox"
                        className="size-4"
                        aria-label={t('employees.signIn.bulk.selectOne', { name: e.name })}
                        checked={selected.includes(e.id)}
                        onChange={(event) => setSelected(event.target.checked ? [...selected, e.id] : selected.filter((id) => id !== e.id))}
                      />
                    </label>
                  )}
                  <PersonLine person={e} />
                </li>
              ))}
            </ul>
          </>
        )}
        {list.isSuccess && <Pager page={page} pages={pages} onPage={setPage} />}
      </Card>
      {/* What can be done with the ticked people. It stays in sight; hidden rather than removed, so that the result of an invitation can still be read. */}
      {canSelect && (
        <div
          className={`sticky bottom-3 z-10 flex-wrap items-center gap-x-4 gap-y-2 rounded-xl border bg-card px-4 py-3 shadow-lg sm:px-5 ${selected.length > 0 ? 'flex' : 'hidden'}`}
        >
          <p role="status" className="me-auto text-sm font-semibold">
            {t('employees.chosen', { count: selected.length })}
          </p>
          <div className="flex flex-wrap gap-2 max-sm:w-full max-sm:*:flex-1">
            {canShift && <BulkShift selected={selected} clearSelection={() => setSelected([])} />}
            {canInvite && <BulkInvite people={selected} done={() => setSelected([])} />}
          </div>
        </div>
      )}

      <Sheet open={adding} onOpenChange={setAdding}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('employees.add')}</SheetTitle>
          </SheetHeader>
          {adding && <EmployeeForm canInvite={canInvite} close={() => setAdding(false)} created={(id) => navigate(`/people/employees/${id}?tab=job`)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}

/** One person: name and number, what they do and where, then two states. On a narrower screen the branch stands beside the number. */
function PersonLine({ person: e }: { person: components['schemas']['EmployeeSummary'] }) {
  const { t } = useTranslation()
  const place = [e.designation, e.department].filter(Boolean).join(' · ')
  return (
    <Link to={`/people/employees/${e.id}`} className="flex min-w-0 flex-1 items-center gap-3 px-4 py-3.5 text-sm focus-visible:outline-none sm:pe-5">
      <div className={`grid min-w-0 flex-1 items-center gap-y-1 sm:max-lg:grid-cols-[minmax(0,1fr)_8.5rem] ${COLUMNS}`}>
        <div className="flex min-w-0 items-center gap-3">
          <Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} />
          <div className="min-w-0">
            <p className="text-base leading-snug font-semibold break-words group-hover:underline group-hover:underline-offset-4">{e.name}</p>
            <p className="break-words text-muted-foreground">
              {e.employeeNumber}
              {e.branch && <span className="lg:hidden"> · {e.branch}</span>}
            </p>
          </div>
        </div>
        <div className="min-w-0 max-lg:ps-[3.25rem]">
          {e.designation ? (
            <>
              <p className="font-medium break-words max-lg:hidden">{e.designation}</p>
              <p className="break-words text-muted-foreground max-lg:hidden">{e.department}</p>
              <p className="break-words lg:hidden">{place}</p>
            </>
          ) : (
            <p className="break-all text-muted-foreground">{e.workEmail || e.contactNumber}</p>
          )}
        </div>
        <p className="min-w-0 break-words max-lg:hidden">{e.branch}</p>
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1 max-sm:ps-[3.25rem] sm:max-lg:col-start-2 sm:max-lg:row-span-2 sm:max-lg:row-start-1 sm:max-lg:flex-col sm:max-lg:items-start lg:contents">
          <Badge variant={e.status === 'ACTIVE' ? 'success' : e.status === 'ON_NOTICE' ? 'warning' : 'outline'}>{e.status ? t(`employees.job.statuses.${e.status}`) : t('employees.noJobYet')}</Badge>
          <p className="flex items-center gap-2 text-muted-foreground">
            <span aria-hidden className={`size-2 shrink-0 rounded-full ${DOTS[e.signIn]}`} />
            {t(`employees.signIn.states.${e.signIn}`)}
          </p>
        </div>
      </div>
      <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground max-sm:hidden rtl:rotate-180" />
    </Link>
  )
}
