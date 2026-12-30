import { useQuery } from '@tanstack/react-query'
import { ChevronRight, ClockAlert, FileWarning, Plane, UserX } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { minutesText } from '../attendance/attendanceValues'
import { shiftClock } from '../attendance/shiftValues'
import { type DateFormat, formatDate, type TimeFormat } from '../company/format'
import { useCan, useModulesOn } from '../tenancy/useCompanies'
import { type AttendanceMonth, filterQuery } from './dashboardValues'
import { NamesCard } from './ListCard'
import { Section } from './Section'

type Props = { legalEntityId: string; branchId: string; dateFormat: DateFormat; timeFormat: TimeFormat }

/** Attendance and leave on the HR dashboard: who is away, absent or late today, missing punches, and the month so far. */
export function TimeCards({ legalEntityId, branchId, dateFormat, timeFormat }: Props) {
  const { t } = useTranslation()
  const seesAttendance = useCan('attendance.view')
  const seesLeave = useCan('leave.view')
  const withAttendance = useModulesOn('attendance') && seesAttendance
  const withLeave = useModulesOn('leave') && seesLeave
  const query = filterQuery(legalEntityId, branchId)
  const attendance = useQuery({
    queryKey: ['dashboard', 'attendance', legalEntityId, branchId],
    enabled: withAttendance,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/dashboard/attendance', { params: { query } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const leave = useQuery({
    queryKey: ['dashboard', 'leave', legalEntityId, branchId],
    enabled: withLeave,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/dashboard/leave', { params: { query } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (!withAttendance && !withLeave) return null
  if ((withAttendance && attendance.isPending) || (withLeave && leave.isPending)) {
    return (
      <div role="status" aria-label={t('app.loading')}>
        <Skeleton className="h-48 w-full" />
      </div>
    )
  }
  const a = attendance.data
  const person = (p: { employeeId: string; name: string }, detail: string) => ({ id: p.employeeId, name: p.name, detail })
  return (
    <>
      <Section title={t('dashboard.group.today')} className={withAttendance && !withLeave ? 'md:grid-cols-3' : 'md:grid-cols-2'}>
        {leave.data && (
          <NamesCard
            name="onLeave"
            icon={Plane}
            count={leave.data.count}
            people={leave.data.items.map((p) => person(p, p.leave.map((l) => (l.part === 'FULL' ? l.leaveType : t('dashboard.halfLeave', { type: l.leaveType, half: t(`leave.mine.half.${l.part}`) }))).join(', ')))}
          />
        )}
        {a && (
          <>
            <NamesCard
              name="absent"
              icon={UserX}
              note={t('dashboard.absentNote', { count: a.absentAfterMinutes })}
              count={a.absent.count}
              people={a.absent.items.map((p) =>
                person(p, t(p.leaveWaiting ? 'dashboard.expectedLeaveWaiting' : 'dashboard.expected', { shift: p.shiftName, time: shiftClock(p.expectedAt ?? '', timeFormat) })),
              )}
            />
            <NamesCard name="late" icon={ClockAlert} count={a.late.count} people={a.late.items.map((p) => person(p, t('time.attendance.late', { time: minutesText(p.lateMinutes ?? 0) })))} />
            <NamesCard
              name="missingPunches"
              icon={FileWarning}
              note={t('dashboard.period.last30')}
              count={a.missingPunches.count}
              people={a.missingPunches.items.map((p) => person(p, t('dashboard.missingDays', { count: p.days ?? 1, date: formatDate(p.lastDay ?? '', dateFormat) })))}
            />
          </>
        )}
        {(attendance.isError || leave.isError) && <p role="alert">{t('error.unknown')}</p>}
      </Section>
      {a && <MonthSoFar month={a.month} dateFormat={dateFormat} />}
    </>
  )
}

/** The month so far, added up for everybody; each person's own numbers are on the Attendance page. */
function MonthSoFar({ month, dateFormat }: { month: AttendanceMonth; dateFormat: DateFormat }) {
  const { t } = useTranslation()
  const numbers = {
    present: month.present,
    halfDays: month.halfDays,
    absentDays: month.absent,
    leaveDays: month.leaveDays,
    lateArrivals: month.lateArrivals,
    missing: month.missingPunches,
    overtime: minutesText(month.overtimeMinutes),
  }
  return (
    <Section title={t('dashboard.group.month')} className="">
      <Card className="gap-0 overflow-hidden py-0" data-testid="card-month">
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 border-b px-5 py-3 text-sm">
          <p className="text-muted-foreground">
            {month.upTo ? t('dashboard.month.range', { from: formatDate(month.month, dateFormat), to: formatDate(month.upTo, dateFormat) }) : t('dashboard.month.begins')}
          </p>
          <Link className="inline-flex min-h-9 items-center gap-1 font-semibold text-primary hover:underline" to="/people/attendance">
            {t('dashboard.month.open')}
            <ChevronRight aria-hidden className="size-4 rtl:rotate-180" />
          </Link>
        </div>
        {month.upTo && (
          <dl className="grid grid-cols-2 gap-x-4 gap-y-5 px-5 py-5 sm:grid-cols-4 xl:grid-cols-7">
            {Object.entries(numbers).map(([key, value]) => (
              <div key={key} className="flex flex-col-reverse justify-end gap-1">
                <dt className="text-sm leading-snug text-muted-foreground">{t(`dashboard.month.${key}`)}</dt>
                <dd className="font-display text-2xl leading-none font-bold tracking-tight tabular-nums">{value}</dd>
              </div>
            ))}
          </dl>
        )}
      </Card>
    </Section>
  )
}
