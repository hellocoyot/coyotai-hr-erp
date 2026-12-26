import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { EmptyState } from '../../components/EmptyState'
import { MonthGrid } from '../../components/MonthGrid'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { daysBetween } from '../employee/documentValues'
import { todayText, weekdayText } from './punchValues'
import { hoursText, shiftClock } from './shiftValues'

type MyTime = components['schemas']['MyTime']
type MyHoliday = MyTime['holidays'][number]

const cardTitle = 'text-[1.0625rem] leading-snug font-semibold'

const useMyTime = (year: number, enabled = true) =>
  useQuery({
    queryKey: ['me', 'time', year],
    enabled,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/time', { params: { query: { year } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })

/**
 * Me → Holidays and time: the next holiday first, then the holidays of a year with the ones still to come on top;
 * my shift and my working week stand beside them. An optional holiday is picked, or undone, in the list until the day before.
 */
export function MyTimePage() {
  const { t } = useTranslation()
  const [today] = useState(() => todayText(new Date()))
  const thisYear = Number(today.slice(0, 4))
  const [year, setYear] = useState(thisYear)
  const now = useMyTime(thisYear)
  const chosen = useMyTime(year)
  // An optional holiday is only a day off for those who picked it.
  const comes = (h: MyHoliday) => h.date >= today && (!h.optional || h.picked)
  const nextHere = now.data?.holidays.find(comes)
  const after = useMyTime(thisYear + 1, now.isSuccess && !nextHere)
  const next = nextHere ?? after.data?.holidays.find(comes)
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('time.my.title')} description={t('time.my.about')} />
      {now.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-80 w-full" />
        </div>
      )}
      {now.isError && <p role="alert">{t('error.unknown')}</p>}
      {now.isSuccess && (
        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem] lg:grid-rows-[auto_1fr] xl:grid-cols-[minmax(0,1fr)_24rem]">
          {next && <NextHoliday holiday={next} today={today} />}
          <div className={`flex min-w-0 flex-col gap-5 lg:col-start-2 lg:row-start-1 ${next ? 'lg:row-span-2' : ''}`}>
            <ShiftCard time={now.data} />
            <WeekCard offs={now.data.weeklyOffs} />
          </div>
          <Card className={`min-w-0 gap-0 overflow-hidden py-0 lg:col-start-1 ${next ? 'lg:row-start-2' : 'lg:row-start-1'}`}>
            <div className="flex items-center justify-between gap-3 border-b px-4 py-3 sm:px-5">
              <div className="min-w-0">
                <h2 className={cardTitle}>{t('time.my.holidays', { year })}</h2>
                {chosen.data?.calendarName && <p className="text-sm break-words text-muted-foreground">{chosen.data.calendarName}</p>}
              </div>
              <div className="flex shrink-0 items-center gap-1">
                <Button variant="outline" size="icon" aria-label={t('time.my.previousYear')} onClick={() => setYear(year - 1)}>
                  <ChevronLeft aria-hidden className="rtl:rotate-180" />
                </Button>
                <span className="min-w-12 text-center text-sm font-semibold tabular-nums">{year}</span>
                <Button variant="outline" size="icon" aria-label={t('time.my.nextYear')} onClick={() => setYear(year + 1)}>
                  <ChevronRight aria-hidden className="rtl:rotate-180" />
                </Button>
              </div>
            </div>
            {chosen.isPending && (
              <div role="status" aria-label={t('app.loading')} className="p-5">
                <Skeleton className="h-40 w-full" />
              </div>
            )}
            {chosen.isError && (
              <p role="alert" className="p-5">
                {t('error.unknown')}
              </p>
            )}
            {chosen.isSuccess && <Holidays time={chosen.data} today={today} />}
          </Card>
        </div>
      )}
    </div>
  )
}

/** The dark card on top: which holiday comes next, and how far away it is. */
function NextHoliday({ holiday, today }: { holiday: MyHoliday; today: string }) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const days = daysBetween(today, holiday.date)
  return (
    <Card data-testid="next-holiday" className="relative min-w-0 gap-1 overflow-hidden border-0 bg-rail p-5 text-white sm:p-7">
      <MonthGrid today={false} className="absolute -end-6 -top-4 h-[220%] opacity-50" />
      <p className="relative text-sm text-rail-foreground">{t('time.my.next')}</p>
      <h2 className="relative font-display text-2xl leading-tight font-bold tracking-tight break-words sm:text-3xl">{holiday.name}</h2>
      <p className="relative mt-2 flex flex-wrap items-center gap-x-3 gap-y-2 text-sm">
        <span className="rounded-full bg-highlight px-3 py-1 font-semibold text-highlight-foreground">
          {days === 0 ? t('time.my.isToday') : days === 1 ? t('time.my.isTomorrow') : t('time.my.inDays', { count: days })}
        </span>
        <span>
          {weekdayText(holiday.date, 'long')}, {formatDate(holiday.date, dateFormat)}
        </span>
      </p>
    </Card>
  )
}

function Holidays({ time, today }: { time: MyTime; today: string }) {
  const { t } = useTranslation()
  const { holidays, optionalLimit, optionalPicked } = time
  if (holidays.length === 0) {
    return (
      <div className="p-5">
        <EmptyState icon={CalendarDays}>{t('time.my.noHolidays')}</EmptyState>
      </div>
    )
  }
  const coming = holidays.filter((h) => h.date >= today)
  // The latest one first, as in the other lists of what has been.
  const past = holidays.filter((h) => h.date < today).reverse()
  return (
    <>
      {optionalLimit > 0 && holidays.some((h) => h.optional) && <p className="border-b bg-info-soft px-4 py-2.5 text-sm text-info sm:px-5">{t('time.my.optionalPicked', { picked: optionalPicked, count: optionalLimit })}</p>}
      {coming.length > 0 && <HolidayList label={t('time.my.coming')} holidays={coming} />}
      {past.length > 0 && <HolidayList label={t('time.my.past')} holidays={past} past />}
    </>
  )
}

function HolidayList({ label, holidays, past }: { label: string; holidays: MyHoliday[]; past?: boolean }) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const client = useQueryClient()
  const change = useMutation({
    mutationFn: async (h: MyHoliday) => {
      const params = { params: { path: { date: h.date } } }
      const path = '/api/v1/me/time/optional-holidays/{date}'
      const { error, response } = h.picked ? await api.DELETE(path, params) : await api.PUT(path, params)
      if (!response.ok) throw new Error(errorCode(error))
    },
    // Leave on that day may have been given back, so the balances are read again too.
    onSettled: () => client.invalidateQueries({ queryKey: ['me'] }),
    onError: (error) => toast.error(t(`error.${error.message}`, { defaultValue: t('error.unknown') })),
  })
  return (
    <section aria-label={label} className="not-first:border-t">
      <h3 className="bg-muted/60 px-4 py-2 text-xs font-semibold text-muted-foreground sm:px-5">{label}</h3>
      <ul className="divide-y border-t">
        {holidays.map((h) => (
          <li key={h.date} className="flex items-center gap-4 px-4 py-3 sm:px-5">
            {/* A leaf of a calendar; the full date stands in words beside it. */}
            <span aria-hidden className={`flex w-12 shrink-0 flex-col items-center rounded-lg py-1.5 leading-none ${past ? 'bg-secondary text-muted-foreground' : 'bg-accent text-accent-foreground'}`}>
              <span className="text-xs font-medium">{new Date(`${h.date}T00:00:00`).toLocaleDateString(undefined, { month: 'short' })}</span>
              <span className="mt-1 font-display text-lg leading-none font-bold tabular-nums">{Number(h.date.slice(8))}</span>
            </span>
            <span className="flex min-w-0 flex-1 flex-wrap items-center justify-between gap-x-4 gap-y-1.5">
              <span className="min-w-0">
                <span className={`block font-semibold break-words ${past ? 'text-muted-foreground' : ''}`}>{h.name}</span>
                <span className="block text-sm text-muted-foreground">
                  {weekdayText(h.date, 'long')}, {formatDate(h.date, dateFormat)}
                </span>
              </span>
              {(h.optional || h.onWeeklyOff) && (
                <span className="flex flex-wrap items-center gap-2">
                  {h.optional && <Badge variant={h.picked ? 'success' : 'outline'}>{t(h.picked ? 'leave.optional.isPicked' : 'time.holidays.optionalBadge')}</Badge>}
                  {h.onWeeklyOff && <Badge variant="secondary">{t('time.my.onWeeklyOff')}</Badge>}
                  {h.canChange && (
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={change.isPending}
                      aria-label={t(h.picked ? 'leave.optional.undoName' : 'leave.optional.pickName', { name: h.name })}
                      onClick={() => change.mutate(h)}
                    >
                      {t(h.picked ? 'leave.optional.undo' : 'leave.optional.pick')}
                    </Button>
                  )}
                </span>
              )}
            </span>
          </li>
        ))}
      </ul>
    </section>
  )
}

function ShiftCard({ time: { shift, branchName } }: { time: MyTime }) {
  const { t } = useTranslation()
  const timeFormat = useCompanySettings().data?.timeFormat ?? 'H24'
  return (
    <Card className="gap-0 overflow-hidden py-0">
      <div className="p-5">
        <h2 className={cardTitle}>{t('time.my.shift')}</h2>
        {branchName && <p className="text-sm break-words text-muted-foreground">{branchName}</p>}
        {shift ? (
          <>
            <p className="mt-4 font-semibold break-words">{shift.name}</p>
            <p className="font-display text-2xl leading-tight font-bold tracking-tight tabular-nums">
              <span className="whitespace-nowrap">{shiftClock(shift.startTime, timeFormat)}</span> – <span className="whitespace-nowrap">{shiftClock(shift.endTime, timeFormat)}</span>
            </p>
            {shift.crossesMidnight && <p className="text-sm text-muted-foreground">{t('time.my.nextDay')}</p>}
            {shift.flexible && <p className="mt-1 text-sm text-muted-foreground">{t('time.my.flexible')}</p>}
          </>
        ) : (
          <p className="mt-3 text-sm text-muted-foreground">{t('time.my.noShift')}</p>
        )}
      </div>
      {shift && (
        <dl className="grid grid-cols-3 divide-x border-t rtl:divide-x-reverse">
          <Length label={t('time.my.fullDay')} value={t('time.my.hours', { hours: hoursText(shift.fullDayMinutes) })} />
          <Length label={t('time.my.halfDay')} value={t('time.my.hours', { hours: hoursText(shift.halfDayMinutes) })} />
          <Length label={t('time.my.break')} value={t('time.my.minutes', { minutes: shift.breakMinutes })} />
        </dl>
      )}
    </Card>
  )
}

function Length({ label, value }: { label: string; value: string }) {
  return (
    <div className="px-3 py-3 text-center">
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="mt-0.5 text-sm font-semibold tabular-nums">{value}</dd>
    </div>
  )
}

/** Every day of the week with what it is for me, so that the days off are seen at once. */
function WeekCard({ offs }: { offs: MyTime['weeklyOffs'] }) {
  const { t } = useTranslation()
  const when = (weeks: number[]) => (weeks.length === 5 ? t('time.my.everyWeek') : t('time.my.weeks', { weeks: weeks.join(', ') }))
  return (
    <Card className="gap-0 overflow-hidden py-0">
      <h2 className={`border-b px-5 py-4 ${cardTitle}`}>{t('time.my.week')}</h2>
      <ul className="divide-y">
        {[1, 2, 3, 4, 5, 6, 7].map((day) => {
          const mine = offs.filter((o) => o.dayOfWeek === day)
          return (
            <li key={day} className={`flex items-start justify-between gap-4 px-5 py-2.5 text-sm ${mine.length ? 'bg-accent/50' : ''}`}>
              <span className={mine.length ? 'font-semibold' : ''}>{t(`setup.day.${day}`)}</span>
              {mine.length === 0 && <span className="text-muted-foreground">{t('time.my.working')}</span>}
              {mine.length > 0 && (
                <span className="flex flex-col text-end">
                  {mine.map((o) => (
                    <span key={String(o.halfDay)}>
                      <span className="font-semibold text-accent-foreground">{t(o.halfDay ? 'setup.branch.halfOff' : 'time.my.off')}</span>
                      <span className="text-muted-foreground"> · {when(o.weeks)}</span>
                    </span>
                  ))}
                </span>
              )}
            </li>
          )
        })}
      </ul>
    </Card>
  )
}
