import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarCheck, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { ExportButton } from '../dataio/ExportButton'
import { useJobChoices } from '../employee/useJobChoices'
import { useCan } from '../tenancy/useCompanies'
import { DayActions } from './DayActions'
import { DayFacts } from './DayLine'
import { PersonSearch } from './PersonSearch'
import { currentMonth, minutesText, monthRange, moveMonth } from './attendanceValues'
import { Segments } from '../../components/Tabs'
import { EmptyState } from '../../components/EmptyState'

const PAGE = 25

/** People → Attendance: each person's calculated days of a month, with totals. HR sees who their role reaches; a manager sees their team. */
export function AttendancePage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const canManage = useCan('attendance.manage')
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
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('time.attendance.hr.title')}
        description={t('time.attendance.hr.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <ExportButton report="attendance-days" permission="attendance.view" filters={{ from, to, branch, department }} />
            {canManage && (
              <Button variant="outline" disabled={again.isPending} onClick={() => again.mutate()}>
                <RefreshCw aria-hidden />
                {t('time.attendance.hr.recalculate')}
              </Button>
            )}
          </div>
        }
      />
      <Card className="gap-4 p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 max-sm:w-full max-sm:justify-between">
            <Button variant="outline" size="icon" aria-label={t('time.attendance.previous')} onClick={() => move(-1)}>
              <ChevronLeft aria-hidden className="rtl:rotate-180" />
            </Button>
            <h2 className="min-w-44 text-center text-lg font-semibold">{monthName}</h2>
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
        {(view === 'days' || canManage) && (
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
        )}
        {view === 'days' && (
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={waiting} onChange={(e) => { setWaiting(e.target.checked); setPage(0) }} />
            {t('time.attendance.hr.waitingOnly')}
          </label>
        )}
        {canManage && <p className="text-sm text-muted-foreground">{t('time.attendance.hr.recalculateHint')}</p>}
      </Card>
      {current.isFetching && !current.data && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {current.isError && <p role="alert">{t('error.unknown')}</p>}
      {view === 'totals' && totals.data && totals.data.length === 0 && <EmptyState icon={CalendarCheck}>{t('time.attendance.hr.none')}</EmptyState>}
      {view === 'totals' && totals.data && totals.data.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="flex flex-col divide-y">
            {totals.data.map((p) => (
              <li key={p.employeeId} className="grid gap-x-8 gap-y-1 px-4 py-3.5 sm:px-5 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)] lg:items-center">
                <div className="flex flex-wrap items-baseline gap-x-3 lg:row-span-2 lg:flex-col">
                  <span className="font-semibold break-words">{p.employeeName}</span>
                  <span className="text-sm text-muted-foreground">{p.employeeNumber}</span>
                </div>
                <p className="text-sm font-medium tabular-nums">
                  {t('time.attendance.hr.line', { present: p.present, half: p.halfDays, absent: p.absent, off: p.weeklyOffs + p.holidays })}
                </p>
                <p className="text-sm text-muted-foreground tabular-nums">
                  {t('time.attendance.hr.more', { late: p.lateDays, worked: minutesText(p.workedMinutes), overtime: minutesText(p.overtimeApprovedMinutes) })}
                  {p.workedOffDays > 0 && ` · ${t('time.attendance.hr.workedOff', { count: p.workedOffDays })}`}
                  {p.missingPunch > 0 && ` · ${t('time.attendance.hr.missing', { count: p.missingPunch })}`}
                  {p.overtimePendingMinutes > 0 && ` · ${t('time.attendance.hr.pending', { time: minutesText(p.overtimePendingMinutes) })}`}
                </p>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {view === 'days' && days.data && days.data.items.length === 0 && <EmptyState icon={CalendarCheck}>{t('time.attendance.hr.none')}</EmptyState>}
      {view === 'days' && days.data && days.data.items.length > 0 && (
        <Card className="gap-2 p-5">
          <p className="text-sm text-muted-foreground">{t('time.punch.hr.count', { count: days.data.total })}</p>
          <ul className="flex flex-col divide-y">
            {days.data.items.map((d) => (
              <li key={`${d.employeeId}-${d.date}`} className="flex flex-col gap-1 py-3">
                <div className="flex flex-wrap items-baseline gap-x-3">
                  <span className="font-semibold break-words">{d.employeeName}</span>
                  <span className="text-sm text-muted-foreground">{d.employeeNumber}</span>
                  <span className="text-sm tabular-nums">{formatDate(d.date, dateFormat)}</span>
                </div>
                <DayFacts day={d} timeFormat={timeFormat} />
                <DayActions day={d} canManage={canManage} />
              </li>
            ))}
          </ul>
          {days.data.total > PAGE && (
            <div className="flex items-center justify-between pt-2">
              <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>
                {t('employees.previous')}
              </Button>
              <Button variant="outline" size="sm" disabled={(page + 1) * PAGE >= days.data.total} onClick={() => setPage(page + 1)}>
                {t('employees.next')}
              </Button>
            </div>
          )}
        </Card>
      )}
    </div>
  )
}
