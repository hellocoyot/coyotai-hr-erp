import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { clock, hoursText } from './shiftValues'

/** Me → Holidays and time: my shift, my branch's weekly offs and the holidays of a year. Read only. */
export function MyTimePage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const [year, setYear] = useState(() => new Date().getFullYear())
  const time = useQuery({
    queryKey: ['me', 'time', year],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/time', { params: { query: { year } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const weekText = (weeks: number[]) => (weeks.length === 5 ? t('time.my.everyWeek') : t('time.my.weeks', { weeks: weeks.join(', ') }))
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('time.my.title')} description={t('time.my.about')} />
      {time.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {time.isError && <p role="alert">{t('error.unknown')}</p>}
      {time.isSuccess && (
        <>
          <Card className="gap-2 p-5">
            <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.my.shift')}</h2>
            {time.data.shift ? (
              <>
                <p>
                  {time.data.shift.name} ·{' '}
                  {time.data.shift.flexible
                    ? t('time.shifts.windowLine', { times: `${clock(time.data.shift.startTime)}–${clock(time.data.shift.endTime)}` })
                    : `${clock(time.data.shift.startTime)}–${clock(time.data.shift.endTime)}${time.data.shift.crossesMidnight ? ` ${t('time.my.nextDay')}` : ''}`}
                </p>
                <p className="text-sm text-muted-foreground">
                  {t('time.shifts.summary', { full: hoursText(time.data.shift.fullDayMinutes), half: hoursText(time.data.shift.halfDayMinutes), rest: time.data.shift.breakMinutes })}
                </p>
              </>
            ) : (
              <p className="text-sm text-muted-foreground">{t('time.my.noShift')}</p>
            )}
            {time.data.branchName && <p className="text-sm text-muted-foreground">{time.data.branchName}</p>}
          </Card>
          <Card className="gap-2 p-5">
            <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.my.weeklyOffs')}</h2>
            {time.data.weeklyOffs.length === 0 ? (
              <p className="text-sm text-muted-foreground">{t('time.my.noWeeklyOffs')}</p>
            ) : (
              <ul className="text-sm">
                {time.data.weeklyOffs.map((o) => (
                  <li key={`${o.dayOfWeek}-${o.halfDay}`}>
                    {t(`setup.day.${o.dayOfWeek}`)} · {weekText(o.weeks)}
                    {o.halfDay && ` · ${t('setup.branch.halfOff')}`}
                  </li>
                ))}
              </ul>
            )}
          </Card>
          <Card className="gap-3 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.my.holidays', { year })}</h2>
                {time.data.calendarName && <p className="text-sm text-muted-foreground">{time.data.calendarName}</p>}
              </div>
              <div className="flex items-center gap-1">
                <Button variant="outline" size="icon" aria-label={t('time.my.previousYear')} onClick={() => setYear(year - 1)}>
                  <ChevronLeft aria-hidden className="rtl:rotate-180" />
                </Button>
                <span className="min-w-12 text-center text-sm">{year}</span>
                <Button variant="outline" size="icon" aria-label={t('time.my.nextYear')} onClick={() => setYear(year + 1)}>
                  <ChevronRight aria-hidden className="rtl:rotate-180" />
                </Button>
              </div>
            </div>
            {time.data.holidays.length === 0 ? (
              <p className="text-sm text-muted-foreground">{t('time.my.noHolidays')}</p>
            ) : (
              <>
                {time.data.optionalLimit > 0 && time.data.holidays.some((h) => h.optional) && <p className="text-sm">{t('time.my.optionalLimit', { count: time.data.optionalLimit })}</p>}
                <ul className="divide-y rounded-lg border">
                  {time.data.holidays.map((h) => (
                    <li key={h.date} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                      <span className="flex min-w-0 flex-col">
                        <span className="font-medium break-words">{h.name}</span>
                        <span className="text-sm text-muted-foreground">
                          {formatDate(h.date, dateFormat)} · {t(`setup.day.${((new Date(`${h.date}T00:00:00Z`).getUTCDay() + 6) % 7) + 1}`)}
                        </span>
                      </span>
                      <span className="flex gap-2">
                        {h.optional && <Badge variant="outline">{t('time.holidays.optionalBadge')}</Badge>}
                        {h.onWeeklyOff && <Badge variant="secondary">{t('time.my.onWeeklyOff')}</Badge>}
                      </span>
                    </li>
                  ))}
                </ul>
              </>
            )}
          </Card>
        </>
      )}
    </div>
  )
}
