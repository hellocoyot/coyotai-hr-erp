import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlarmClockPlus, CalendarCheck, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { type Column, DataTable } from '../../components/DataTable'
import { EmptyState } from '../../components/EmptyState'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { Segments } from '../../components/Tabs'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { ExportButton } from '../dataio/ExportButton'
import { PersonCell } from '../employee/PersonCell'
import { useJobChoices } from '../employee/useJobChoices'
import { useTeam } from '../employee/useTeam'
import { useCan } from '../tenancy/useCompanies'
import { DayActions } from './DayActions'
import { DayBadges, DayTimes } from './DayLine'
import { NoShiftButton } from './NoShiftSheet'
import { PersonSearch } from '../employee/PersonSearch'
import { SetupWarnings } from './SetupWarnings'
import { currentMonth, type DayView, leaveDays, minutesText, monthRange, moveMonth } from './attendanceValues'

const PAGE = 25

type Totals = components['schemas']['AttendanceTotals']

/** Something about the month that is worth a look. */
const hasNote = (p: Totals) => p.workedOffDays > 0 || p.missingPunch > 0 || p.noShift > 0 || p.overtimePendingMinutes > 0 || p.extraShiftsPending > 0 || p.extraShiftsApproved > 0 || p.extraOvertimeApprovedMinutes > 0 || p.dayOffExtraPayMinutes > 0 || p.overLimitMinutes > 0 || p.longDutyDays > 0

/** A number in the table; nothing to see (zero) stays in the background. */
function Count({ value, text, className = '' }: { value: number; text?: string; className?: string }) {
  return <span className={value === 0 ? 'text-muted-foreground' : `font-semibold ${className}`}>{text ?? value}</span>
}

/** People → Attendance: each person's calculated days of a month, with totals. HR sees who their role reaches; a manager sees their team. */
export function AttendancePage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const canManage = useCan('attendance.manage')
  const canAssign = useCan('attendance.assign')
  const team = useTeam(!canAssign)
  const choices = useJobChoices()
  const [month, setMonth] = useState(currentMonth)
  const [view, setView] = useState<'totals' | 'days'>('totals')
  const [branch, setBranch] = useState('')
  const [department, setDepartment] = useState('')
  const [person, setPerson] = useState({ id: '', label: '' })
  const [page, setPage] = useState(0)
  const [waiting, setWaiting] = useState(false)
  const { from, to } = monthRange(month)
  const filters = { from, to, branchId: branch || undefined, departmentId: department || undefined }
  const totals = useQuery({
    queryKey: ['attendance', 'totals', month, branch, department],
    enabled: view === 'totals',
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/totals', { params: { query: filters } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const days = useQuery({
    queryKey: ['attendance', 'days', month, branch, department, person.id, waiting, page],
    enabled: view === 'days',
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/days', {
        params: { query: { ...filters, employeeId: person.id || undefined, waiting: waiting || undefined, page, size: PAGE } },
      })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const again = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/attendance/recalculate', { body: { employeeId: person.id || undefined, from, to } })
      if (!data) throw new Error(errorCode(error) || String(response.status))
      return data
    },
    onSuccess: async (data) => {
      toast.success(t('time.attendance.hr.recalculated', { count: data.changed }))
      await queryClient.invalidateQueries({ queryKey: ['attendance'] })
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const monthName = new Date(`${month}-01T00:00:00`).toLocaleDateString(undefined, { month: 'long', year: 'numeric' })
  const move = (by: number) => {
    setMonth(moveMonth(month, by))
    setPage(0)
  }
  const current = view === 'totals' ? totals : days
  // The month's totals arrive for everyone at once, so the chosen person is picked out here.
  const people = totals.data?.filter((p) => !person.id || p.employeeId === person.id) ?? []
  const rows = view === 'totals' ? people.length : days.data?.items.length
  const col = (key: string) => t(`time.attendance.hr.col.${key}`)
  const totalColumns: Column<Totals>[] = [
    { key: 'person', head: col('person'), main: true, cell: (p) => <PersonCell id={p.employeeId} name={p.employeeName} number={p.employeeNumber} /> },
    { key: 'present', head: col('present'), number: true, cell: (p) => <Count value={p.present} /> },
    { key: 'half', head: col('half'), number: true, cell: (p) => <Count value={p.halfDays} /> },
    { key: 'absent', head: col('absent'), number: true, cell: (p) => <Count value={p.absent} className="text-danger" /> },
    { key: 'leave', head: col('leave'), number: true, cell: (p) => <Count value={leaveDays(p)} /> },
    { key: 'off', head: col('off'), number: true, cell: (p) => <Count value={p.weeklyOffs + p.holidays} /> },
    { key: 'late', head: col('late'), number: true, cell: (p) => <Count value={p.lateDays} className="text-warning" /> },
    { key: 'worked', head: col('worked'), number: true, cell: (p) => <Count value={p.workedMinutes} text={minutesText(p.workedMinutes)} /> },
    { key: 'overtime', head: col('overtime'), number: true, cell: (p) => <Count value={p.overtimeApprovedMinutes} text={minutesText(p.overtimeApprovedMinutes)} /> },
    {
      key: 'check',
      head: col('check'),
      full: true,
      cell: (p) =>
        hasNote(p) && (
          <div className="flex flex-wrap gap-1.5">
            {p.missingPunch > 0 && <Badge variant="destructive">{t('time.attendance.hr.missing', { count: p.missingPunch })}</Badge>}
            {p.noShift > 0 && <Badge variant="destructive">{t('time.attendance.hr.noShift', { count: p.noShift })}</Badge>}
            {p.overtimePendingMinutes > 0 && <Badge variant="warning">{t('time.attendance.hr.pending', { time: minutesText(p.overtimePendingMinutes) })}</Badge>}
            {p.workedOffPendingDays > 0 && <Badge variant="warning">{t('time.attendance.hr.workedOffWaiting', { count: p.workedOffPendingDays })}</Badge>}
            {p.extraShiftsPending > 0 && <Badge variant="warning">{t('time.attendance.hr.extraWaiting', { count: p.extraShiftsPending })}</Badge>}
            {p.longDutyDays > 0 && <Badge variant="warning">{t('time.attendance.hr.longDuty', { count: p.longDutyDays })}</Badge>}
            {p.overLimitMinutes > 0 && <Badge variant="outline">{t('time.attendance.overLimit', { time: minutesText(p.overLimitMinutes) })}</Badge>}
            {p.extraShiftsApproved > 0 && <Badge variant="outline">{t('time.attendance.hr.extraShifts', { count: p.extraShiftsApproved })}</Badge>}
            {p.extraOvertimeApprovedMinutes > 0 && <Badge variant="outline">{t('time.attendance.hr.extraOvertime', { time: minutesText(p.extraOvertimeApprovedMinutes) })}</Badge>}
            {p.dayOffExtraPayMinutes > 0 && <Badge variant="outline">{t('time.attendance.hr.dayOffPay', { time: minutesText(p.dayOffExtraPayMinutes) })}</Badge>}
            {p.workedOffDays > 0 && <Badge variant="outline">{t('time.attendance.hr.workedOff', { count: p.workedOffDays })}</Badge>}
          </div>
        ),
    },
  ]
  const dayColumns: Column<DayView>[] = [
    { key: 'person', head: col('person'), main: true, cell: (d) => <PersonCell id={d.employeeId} name={d.employeeName} number={d.employeeNumber} /> },
    { key: 'date', head: col('date'), cell: (d) => <span className="whitespace-nowrap">{formatDate(d.date, dateFormat)}</span> },
    { key: 'times', head: col('times'), cell: (d) => (d.firstIn || d.lastOut ? <DayTimes stacked day={d} timeFormat={timeFormat} /> : null) },
    {
      key: 'status',
      head: col('status'),
      full: true,
      cell: (d) => (
        <>
          <DayBadges day={d} />
          <DayActions day={d} canManage={canManage} />
        </>
      ),
    },
  ]
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('time.attendance.hr.title')}
        description={t('time.attendance.hr.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <NoShiftButton />
            {(canAssign || !!team.data?.length) && (
              <Button asChild variant="outline">
                <Link to="/people/extra-work?ask=1">
                  <AlarmClockPlus aria-hidden />
                  {t('time.extra.ask')}
                </Link>
              </Button>
            )}
            {/* The file holds what the page shows: the totals of the month, or its days. */}
            <ExportButton
              report={view === 'totals' ? 'attendance-totals' : 'attendance-days'}
              permission="attendance.view"
              filters={{ from, to, branch, department, employee: person.id, waiting: view === 'days' && waiting ? 'waiting' : '' }}
            />
            {canManage && (
              <Button variant="outline" disabled={again.isPending} onClick={() => again.mutate()}>
                <RefreshCw aria-hidden />
                {t('time.attendance.hr.recalculate')}
              </Button>
            )}
          </div>
        }
      />
      <SetupWarnings />
      <Card className="gap-0 py-0">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b px-4 py-3 sm:px-5">
          <div className="flex items-center gap-2 max-sm:w-full max-sm:justify-between">
            <Button variant="outline" size="icon" aria-label={t('time.attendance.previous')} onClick={() => move(-1)}>
              <ChevronLeft aria-hidden className="rtl:rotate-180" />
            </Button>
            <h2 className="text-center sm:min-w-44 text-lg font-semibold">{monthName}</h2>
            <Button variant="outline" size="icon" aria-label={t('time.attendance.next')} onClick={() => move(1)}>
              <ChevronRight aria-hidden className="rtl:rotate-180" />
            </Button>
          </div>
          <Segments
            label={t('time.attendance.hr.view')}
            value={view}
            onChange={(key) => setView(key)}
            items={[
              { key: 'totals', label: t('time.attendance.hr.totals') },
              { key: 'days', label: t('time.attendance.hr.daily') },
            ]}
          />
        </div>
        <div className="grid items-start gap-3 p-4 sm:p-5 xl:grid-cols-[2fr_1fr]">
        {choices.isSuccess && (
          <div className="grid gap-3 sm:grid-cols-2">
            <SelectField label={t('time.punch.hr.branch')} value={branch} onChange={(e) => { setBranch(e.target.value); setPage(0) }}>
              <option value="">{t('time.punch.hr.allBranches')}</option>
              {choices.data.branches.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </SelectField>
            <SelectField label={t('time.punch.hr.department')} value={department} onChange={(e) => { setDepartment(e.target.value); setPage(0) }}>
              <option value="">{t('time.punch.hr.allDepartments')}</option>
              {choices.data.departments.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))}
            </SelectField>
          </div>
        )}
        <PersonSearch
          label={t('time.punch.hr.person')}
          value={person.id}
          valueLabel={person.label}
          emptyLabel={t('time.punch.hr.everyone')}
          onChange={(id, label) => {
            setPerson({ id, label })
            setPage(0)
          }}
        />
        {view === 'days' && (
          <label className="flex w-fit items-center gap-2.5 text-sm font-medium">
            <input type="checkbox" checked={waiting} onChange={(e) => { setWaiting(e.target.checked); setPage(0) }} />
            {t('time.attendance.hr.waitingOnly')}
          </label>
        )}
        </div>
        {canManage && <p className="border-t px-4 py-3 text-sm text-muted-foreground sm:px-5">{t('time.attendance.hr.recalculateHint')}</p>}
      </Card>
      {current.isFetching && !current.data && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {current.isError && <p role="alert">{t('error.unknown')}</p>}
      {current.data && rows === 0 && <EmptyState icon={CalendarCheck}>{t('time.attendance.hr.none')}</EmptyState>}
      {view === 'totals' && totals.data && people.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <DataTable wide label={t('time.attendance.hr.totals')} columns={totals.data.some(hasNote) ? totalColumns : totalColumns.filter((c) => c.key !== 'check')} rows={people} rowKey={(p) => p.employeeId} />
        </Card>
      )}
      {view === 'days' && days.data && days.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <p className="border-b px-4 py-3 text-sm font-medium sm:px-5">{t('time.attendance.hr.count', { count: days.data.total })}</p>
          <DataTable label={t('time.attendance.hr.daily')} columns={dayColumns} rows={days.data.items} rowKey={(d) => `${d.employeeId}-${d.date}`} />
          <Pager page={page} pages={Math.ceil(days.data.total / PAGE)} onPage={setPage} />
        </Card>
      )}
    </div>
  )
}
