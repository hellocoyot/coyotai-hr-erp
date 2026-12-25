import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { TimeFormat } from '../company/format'
import { minutesText, type DayView } from './attendanceValues'
import { DayBadges } from './DayLine'
import { PunchList } from './PunchPage'
import { clockText } from './punchValues'

/**
 * One of my days, opened: how it counts, the times it was worked out from, and its punches with the latest on top.
 * With an action (a button) the punches scroll under it, so it stays in sight however many there are.
 */
export function MyDay({ day, timeFormat, action }: { day: DayView; timeFormat: TimeFormat; action?: ReactNode }) {
  const { t } = useTranslation()
  const punches = useQuery({
    queryKey: ['me', 'day-punches', day.date],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/punches', { params: { query: { from: day.date, to: day.date } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const clock = (instant?: string) => (instant ? clockText(instant, day.timeZone ?? 'UTC', timeFormat) : '–')
  const facts: [string, string][] = [
    [t('time.attendance.my.firstIn'), clock(day.firstIn)],
    [t('time.attendance.my.lastOut'), clock(day.lastOut)],
    [t('time.attendance.hr.col.worked'), day.workedMinutes > 0 ? minutesText(day.workedMinutes) : '–'],
    [t('time.card.title'), day.shiftName ?? '–'],
  ]
  return (
    <div className={`flex flex-col gap-4 px-5 ${action ? 'min-h-0 flex-1' : 'pb-2'}`}>
      <DayBadges day={day} />
      <dl className="grid grid-cols-2 gap-x-6 gap-y-3 rounded-lg border bg-muted/60 px-4 py-3">
        {facts.map(([label, value]) => (
          <div key={label} className="min-w-0">
            <dt className="text-xs text-muted-foreground">{label}</dt>
            <dd className="mt-0.5 font-semibold break-words tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
      {action}
      <section className={action ? 'flex min-h-0 flex-1 flex-col' : undefined}>
        <h3 className="flex items-center gap-2 font-semibold">
          {t('time.attendance.my.punches')}
          {!!punches.data?.length && <span className="rounded-full bg-secondary px-2 py-0.5 text-xs text-secondary-foreground tabular-nums">{punches.data.length}</span>}
        </h3>
        {punches.isPending && <Skeleton className="mt-2 h-20 w-full" />}
        {punches.isError && (
          <p role="alert" className="mt-2 text-sm">
            {t('error.unknown')}
          </p>
        )}
        {punches.data?.length === 0 && <p className="mt-1 text-sm text-muted-foreground">{t('time.correction.noPunches')}</p>}
        {!!punches.data?.length && (
          <div className={action ? '-mx-5 min-h-0 overflow-y-auto px-5' : undefined}>
            <PunchList punches={punches.data} timeFormat={timeFormat} />
          </div>
        )}
      </section>
    </div>
  )
}
