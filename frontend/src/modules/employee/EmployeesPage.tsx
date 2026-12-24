import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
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

/** People → Employees: search, page through, add. */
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

  return (
    <>
      <PageHeader
        title={t('employees.title')}
        description={t('employees.subtitle')}
        action={
          <div className="flex flex-wrap gap-2">
            <ExportButton report="employees" permission="employee.view" filters={{ search, department, branch, status }} />
            <ImportButton kind="employees" label={t('employees.title')} permission="employee.create" refresh={['employees']} />
            {canCreate && (
              <Button onClick={() => setAdding(true)}>
                <Plus />
                {t('employees.add')}
              </Button>
            )}
          </div>
        }
      />
      <Card className="gap-4 p-4 sm:p-5">
        <Input
          type="search"
          className="sm:max-w-md"
          aria-label={t('employees.search')}
          placeholder={t('employees.search')}
          value={typed}
          onChange={(event) => setTyped(event.target.value)}
        />
        {choices.isSuccess && (
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <SelectField label={t('employees.filters.department')} value={department} onChange={(e) => { setDepartment(e.target.value); setPage(0); setSelected([]) }}>
              <option value="">{t('employees.filters.all')}</option>
              {choices.data.departments.map((d) => (
                <option key={d.id} value={d.id}>{d.name}</option>
              ))}
            </SelectField>
            <SelectField label={t('employees.filters.branch')} value={branch} onChange={(e) => { setBranch(e.target.value); setPage(0); setSelected([]) }}>
              <option value="">{t('employees.filters.all')}</option>
              {choices.data.branches.map((b) => (
                <option key={b.id} value={b.id}>{b.name}</option>
              ))}
            </SelectField>
            <SelectField label={t('employees.filters.status')} value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); setSelected([]) }}>
              <option value="">{t('employees.filters.all')}</option>
              {STATUSES.map((s) => (
                <option key={s} value={s}>{t(`employees.job.statuses.${s}`)}</option>
              ))}
            </SelectField>
            <SelectField label={t('employees.filters.signIn')} value={signIn} onChange={(e) => { setSignIn(e.target.value); setPage(0); setSelected([]) }}>
              <option value="">{t('employees.filters.all')}</option>
              {SIGN_INS.map((s) => (
                <option key={s} value={s}>{t(`employees.signIn.states.${s}`)}</option>
              ))}
            </SelectField>
          </div>
        )}
      </Card>
      {canSelect && list.isSuccess && list.data.total > 0 && (
        <div className="flex flex-wrap items-center gap-x-4 gap-y-3">
          <label className="flex w-fit items-center gap-2.5 text-sm font-medium sm:me-auto sm:ps-5">
            <input
              type="checkbox"
              className="size-4"
              checked={list.data.items.length > 0 && list.data.items.every((e) => selected.includes(e.id))}
              onChange={(event) => {
                const here = list.data.items.map((e) => e.id)
                setSelected(event.target.checked ? [...new Set([...selected, ...here])] : selected.filter((id) => !here.includes(id)))
              }}
            />
            {t('employees.signIn.bulk.selectPage')}
          </label>
          {canShift && <BulkShift selected={selected} clearSelection={() => setSelected([])} />}
          {canInvite && <BulkInvite
            selected={selected}
            total={list.data.total}
            filters={{ q: search, department: department || undefined, branch: branch || undefined, status: (status || undefined) as (typeof STATUSES)[number] | undefined, signIn: (signIn || undefined) as (typeof SIGN_INS)[number] | undefined }}
            clearSelection={() => setSelected([])}
          />}
        </div>
      )}
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-16 w-full" />
          ))}
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {list.data.items.length === 0 && (
            <p className="p-8 text-center text-muted-foreground">{t(search ? 'employees.noMatch' : 'employees.empty')}</p>
          )}
          <ul className="divide-y">
            {list.data.items.map((e) => (
              <li key={e.id} className="flex items-center">
                {canSelect && (
                  <input
                    type="checkbox"
                    className="ms-4"
                    aria-label={t('employees.signIn.bulk.selectOne', { name: e.name })}
                    checked={selected.includes(e.id)}
                    onChange={(event) => setSelected(event.target.checked ? [...selected, e.id] : selected.filter((id) => id !== e.id))}
                  />
                )}
                <Link to={`/people/employees/${e.id}`} className="flex min-w-0 flex-1 items-center gap-3 px-4 py-3.5 sm:px-5 hover:bg-accent/60 focus-visible:bg-accent focus-visible:outline-none">
                  <Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} />
                  <div className="grid min-w-0 flex-1 items-center gap-x-6 gap-y-1 lg:grid-cols-[minmax(0,1.2fr)_minmax(0,1.5fr)_8.5rem]">
                    <p className="min-w-0">
                      <span className="block truncate font-semibold">{e.name}</span>
                      <span className="block truncate text-sm text-muted-foreground">{e.employeeNumber}</span>
                    </p>
                    <p className="truncate text-sm text-muted-foreground">
                      {[e.designation, e.department, e.branch].filter(Boolean).join(' · ') || [e.workEmail, e.contactNumber].filter(Boolean).join(' · ')}
                    </p>
                    <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground lg:flex-col lg:items-start">
                      <Badge variant={e.status === 'ACTIVE' ? 'success' : e.status === 'ON_NOTICE' ? 'warning' : 'outline'}>
                        {e.status ? t(`employees.job.statuses.${e.status}`) : t('employees.noJobYet')}
                      </Badge>
                      {t(`employees.signIn.states.${e.signIn}`)}
                    </p>
                  </div>
                </Link>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {list.isSuccess && list.data.total > SIZE && (
        <nav aria-label={t('employees.pages')} className="flex items-center justify-between gap-3">
          <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
            {t('employees.previous')}
          </Button>
          <span className="text-sm text-muted-foreground">{t('employees.pageOf', { page: page + 1, pages })}</span>
          <Button variant="outline" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            {t('employees.next')}
          </Button>
        </nav>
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
