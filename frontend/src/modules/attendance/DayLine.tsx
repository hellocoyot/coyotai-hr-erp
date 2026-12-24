import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import type { TimeFormat } from '../company/format'
import { clockText } from './punchValues'
import { minutesText, statusLook, type DayView } from './attendanceValues'

/** The facts of one calculated day, as small badges and one line of times: used on my page and on the HR list. */
export function DayFacts({ day, timeFormat }: { day: DayView; timeFormat: TimeFormat }) {
  const { t } = useTranslation()
  const zone = day.timeZone ?? 'UTC'
  return (
    <div className="flex flex-col gap-1">
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant={statusLook[day.status].variant}>{t(`time.attendance.status.${day.status}`)}</Badge>
        {day.lateMinutes > 0 && <Badge variant="outline">{t('time.attendance.late', { time: minutesText(day.lateMinutes) })}</Badge>}
        {day.earlyMinutes > 0 && <Badge variant="outline">{t('time.attendance.early', { time: minutesText(day.earlyMinutes) })}</Badge>}
        {day.workedOnOffDay && <Badge variant="outline">{t('time.attendance.workedOff')}</Badge>}
        {day.reward && day.reward !== 'NONE' && (
          <Badge variant="outline">
            {t(`time.attendance.reward.${day.reward}`, { days: day.rewardDays })} · {t(`time.attendance.rewardStatus.${day.rewardStatus}`)}
          </Badge>
        )}
        {day.markedAbsent && <Badge variant="outline">{t('time.attendance.markedAbsent')}</Badge>}
        {day.regularized && <Badge variant="outline">{t('time.attendance.regularized')}</Badge>}
        {day.requestWaiting && <Badge variant="secondary">{t('time.attendance.requestWaiting')}</Badge>}
        {day.overtimeMinutes > 0 && (
          <Badge variant="outline">{t(`time.attendance.overtime.${day.overtimeStatus}`, { time: minutesText(day.overtimeMinutes) })}</Badge>
        )}
      </div>
      {(day.firstIn || day.lastOut) && (
        <p className="text-sm text-muted-foreground tabular-nums">
          {day.firstIn ? clockText(day.firstIn, zone, timeFormat) : '–'} → {day.lastOut ? clockText(day.lastOut, zone, timeFormat) : '–'}
          {day.workedMinutes > 0 && ` · ${t('time.attendance.worked', { time: minutesText(day.workedMinutes) })}`}
          {day.shiftName && ` · ${day.shiftName}`}
        </p>
      )}
    </div>
  )
}
