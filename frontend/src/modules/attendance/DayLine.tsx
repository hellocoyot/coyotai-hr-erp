import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import type { TimeFormat } from '../company/format'
import { clockText } from './punchValues'
import { minutesText, statusLook, type DayView } from './attendanceValues'
import { extraText } from './extraShifts'

/** How the day counts, and what is special about it. */
export function DayBadges({ day }: { day: DayView }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap items-center gap-2">
      <Badge variant={statusLook[day.status].variant}>{t(`time.attendance.status.${day.status}`)}</Badge>
      {[day.paidLeaveDays, day.unpaidLeaveDays].map((days, i) => days === 0.5 && <Badge key={i} variant="info">{t(i === 0 ? 'time.attendance.halfLeave' : 'time.attendance.halfUnpaidLeave')}</Badge>)}
      {(day.status === 'ON_LEAVE' || day.status === 'UNPAID_LEAVE') && day.workedMinutes > 0 && <Badge variant="warning">{t('time.attendance.workedOnLeave')}</Badge>}
      {day.lateMinutes > 0 && <Badge variant="warning">{t('time.attendance.late', { time: minutesText(day.lateMinutes) })}</Badge>}
      {day.earlyMinutes > 0 && <Badge variant="warning">{t('time.attendance.early', { time: minutesText(day.earlyMinutes) })}</Badge>}
      {day.workedOnOffDay && <Badge variant={day.dayOffStatus === 'PENDING' ? 'warning' : 'outline'}>{t(`time.attendance.workedOff.${day.dayOffStatus}`)}</Badge>}
      {day.punchNotNeeded && day.status === 'PRESENT' && <Badge variant="outline">{t('time.attendance.punchNotNeeded')}</Badge>}
      {day.markedAbsent && <Badge variant="outline">{t('time.attendance.markedAbsent')}</Badge>}
      {day.regularized && <Badge variant="outline">{t('time.attendance.regularized')}</Badge>}
      {day.creditMinutes > 0 && <Badge variant="outline">{t('time.attendance.credit', { time: minutesText(day.creditMinutes) })}</Badge>}
      {day.requestWaiting && <Badge variant="warning">{t('time.attendance.requestWaiting')}</Badge>}
      {day.overtimeMinutes > 0 && (
        <Badge variant="outline">{t(`time.attendance.overtime.${day.overtimeStatus}`, { time: minutesText(day.overtimeMinutes) })}</Badge>
      )}
      {day.overLimitMinutes > 0 && <Badge variant="outline">{t('time.attendance.overLimit', { time: minutesText(day.overLimitMinutes) })}</Badge>}
      {day.extraShifts.map((extra) => (
        <Badge key={extra.id} className="whitespace-normal" variant={extra.approvalStatus === 'PENDING' ? 'warning' : extra.state === 'MISSING_PUNCH' ? 'destructive' : 'outline'}>
          {extraText(t, extra)}
        </Badge>
      ))}
      {day.longDutyMinutes > 0 && <Badge variant="warning">{t('time.attendance.longDuty', { time: minutesText(day.longDutyMinutes) })}</Badge>}
    </div>
  )
}

/** First in and last out on the branch's clock, with the hours worked. Stacked (for HR) the shift is there too. Nothing on a day without punches. */
export function DayTimes({ day, timeFormat, stacked }: { day: DayView; timeFormat: TimeFormat; stacked?: boolean }) {
  const { t } = useTranslation()
  const zone = day.timeZone ?? 'UTC'
  if (!day.firstIn && !day.lastOut) return null
  const times = `${day.firstIn ? clockText(day.firstIn, zone, timeFormat) : '–'} → ${day.lastOut ? clockText(day.lastOut, zone, timeFormat) : '–'}`
  const worked = day.workedMinutes > 0 && t('time.attendance.worked', { time: minutesText(day.workedMinutes) })
  if (stacked) {
    const rest = [worked, day.shiftName].filter(Boolean)
    return (
      <>
        <p className="font-medium @2xl:whitespace-nowrap">{times}</p>
        {rest.length > 0 && <p className="text-muted-foreground">{rest.join(' · ')}</p>}
      </>
    )
  }
  return (
    <p className="text-sm text-muted-foreground tabular-nums">
      {times}
      {worked && (
        <>
          {' · '}
          <span className="whitespace-nowrap">{worked}</span>
        </>
      )}
    </p>
  )
}
