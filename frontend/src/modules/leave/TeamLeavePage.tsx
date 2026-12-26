import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { CalendarCheck, CalendarDays, Plane, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { useCompanySettings } from '../company/useCompanySettings'
import { ExportButton } from '../dataio/ExportButton'
import { ImportButton } from '../dataio/ImportButton'
import { PersonSearch } from '../employee/PersonSearch'
import { useJobChoices } from '../employee/useJobChoices'
import { useCan } from '../tenancy/useCompanies'
import { EnterLeaveForm } from './EnterLeaveForm'
import { Refused, refusedText } from './leaveValues'
import { TeamLeaveDetail } from './TeamLeaveDetail'
import { TeamLeaveLines } from './TeamLeaveLines'
import { YearEndList } from './YearEndList'

const PAGE = 25
const STATUSES = ['OPEN', 'APPROVED', 'REJECTED', 'WITHDRAWN', 'CANCELLED'] as const
const MISSING = 'MISSING'
const blank = { typeId: '', status: '', from: '', to: '', branchId: '', departmentId: '' }

/** People → Leave: the leave of everyone my role (or my team) reaches, the latest first. Tap a line to open it. */
export function TeamLeavePage() {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const choices = useJobChoices()
  const [filter, setFilter] = useState(blank)
  const [person, setPerson] = useState({ id: '', label: '' })
  const [page, setPage] = useState(0)
  const [shown, setShown] = useState<string>()
  const [open, setOpen] = useState(false)
  const [yearEnd, setYearEnd] = useState(false)
  const seesYearEnd = useCan('leave.view')
  const status = STATUSES.find((s) => s === filter.status)
  const missing = filter.status === MISSING
  const list = useQuery({
    queryKey: ['leave-requests', 'list', filter, person.id, page],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/leave-requests', {
        params: {
          query: {
            typeId: filter.typeId || undefined,
            status,
            from: filter.from || undefined,
            to: filter.to || undefined,
            branchId: filter.branchId || undefined,
            departmentId: filter.departmentId || undefined,
            employeeId: person.id || undefined,
            documentMissing: missing,
            page,
            size: PAGE,
          },
        },
      })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const set = (patch: Partial<typeof blank>) => {
    setFilter((f) => ({ ...f, ...patch }))
    setPage(0)
  }
  const show = (id?: string) => {
    setShown(id)
    setOpen(true)
  }
  const request = list.data?.items.find((r) => r.request.id === shown)
  const close = () => setOpen(false)
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('leave.hr.title')}
        description={t('leave.hr.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <Button asChild variant="outline">
              <Link to="/people/leave/calendar">
                <CalendarDays aria-hidden />
                {t('leave.calendar.open')}
              </Link>
            </Button>
            <ExportButton
              report="leave-requests"
              permission="leave.view"
              filters={{ type: filter.typeId, status: status ?? '', document: missing ? 'missing' : '', from: filter.from, to: filter.to, branch: filter.branchId, department: filter.departmentId, employee: person.id }}
            />
            <ImportButton kind="leave-openings" label={t('leave.hr.openings')} button={t('leave.hr.importOpenings')} permission="leave.manage" refresh={['employees', 'leave-requests', 'me']} />
            {seesYearEnd && (
              <Button variant="outline" onClick={() => setYearEnd(true)}>
                <CalendarCheck aria-hidden />
                {t('leave.end.title')}
              </Button>
            )}
            {list.data?.canManage && (
              <Button onClick={() => show()}>
                <Plus aria-hidden />
                {t('leave.hr.enter')}
              </Button>
            )}
          </div>
        }
      />
      <Card className="grid grid-cols-2 items-start gap-3 p-4 sm:p-5 lg:grid-cols-4">
        <SelectField label={t('leave.mine.kind')} value={filter.typeId} onChange={(e) => set({ typeId: e.target.value })}>
          <option value="">{t('leave.hr.allKinds')}</option>
          {list.data?.types.map((type) => (
            <option key={type.id} value={type.id}>
              {type.name}
            </option>
          ))}
        </SelectField>
        <SelectField label={t('leave.hr.status')} value={filter.status} onChange={(e) => set({ status: e.target.value })}>
          <option value="">{t('leave.hr.allStatuses')}</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {t(`leave.mine.status.${s === 'OPEN' ? 'WAITING' : s}`)}
            </option>
          ))}
          <option value={MISSING}>{t('leave.mine.missing')}</option>
        </SelectField>
        <Field label={t('leave.hr.from')} type="date" value={filter.from} onChange={(e) => set({ from: e.target.value })} />
        <Field label={t('leave.hr.to')} type="date" min={filter.from || undefined} value={filter.to} onChange={(e) => set({ to: e.target.value })} />
        {choices.isSuccess && (
          <>
            <SelectField label={t('leave.hr.branch')} value={filter.branchId} onChange={(e) => set({ branchId: e.target.value })}>
              <option value="">{t('leave.hr.allBranches')}</option>
              {choices.data.branches.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </SelectField>
            <SelectField label={t('leave.hr.department')} value={filter.departmentId} onChange={(e) => set({ departmentId: e.target.value })}>
              <option value="">{t('leave.hr.allDepartments')}</option>
              {choices.data.departments.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))}
            </SelectField>
          </>
        )}
        <div className="col-span-2">
          <PersonSearch
            label={t('leave.hr.person')}
            value={person.id}
            valueLabel={person.label}
            emptyLabel={t('leave.hr.everyone')}
            onChange={(id, label) => {
              setPerson({ id, label })
              setPage(0)
            }}
          />
        </div>
      </Card>
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{refusedText(t, list.error)}</p>}
      {list.data?.items.length === 0 && <EmptyState icon={Plane}>{t('leave.hr.none')}</EmptyState>}
      {!!list.data?.items.length && (
        <Card className="gap-0 overflow-hidden py-0">
          <p className="border-b px-4 py-3 text-sm font-medium sm:px-5">{t('leave.hr.count', { count: list.data.total })}</p>
          <TeamLeaveLines items={list.data.items} named format={format} open={(r) => show(r.request.id)} />
          <Pager page={page} pages={Math.ceil(list.data.total / PAGE)} onPage={setPage} />
        </Card>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{request?.request.leaveType ?? t('leave.hr.enter')}</SheetTitle>
          </SheetHeader>
          {request ? <TeamLeaveDetail key={request.request.id} item={request} close={close} /> : !shown && <EnterLeaveForm close={close} />}
        </SheetContent>
      </Sheet>
      <Sheet open={yearEnd} onOpenChange={setYearEnd}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('leave.end.title')}</SheetTitle>
          </SheetHeader>
          <YearEndList branchId={filter.branchId} departmentId={filter.departmentId} format={format} />
        </SheetContent>
      </Sheet>
    </div>
  )
}
