import { useQuery } from '@tanstack/react-query'
import { AlarmClockPlus, CalendarDays, ChevronLeft, ChevronRight, Hourglass, PencilLine } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { PageHeader } from '../../components/PageHeader'
import { Segments } from '../../components/Tabs'
import { useWide } from '../../components/useWide'
import { type DateFormat, formatDate, type TimeFormat } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { approvedOvertime, calendarWeeks, currentMonth, dayTotals, minutesText, monthRange, moveMonth, statusLook, type Cell, type DayView } from './attendanceValues'
import { CorrectionForm } from './CorrectionForm'
import { DayBadges, DayTimes } from './DayLine'
import { kindText, planOf, statusLooks } from './extraWork'
import { MyDay } from './MyDay'
import { clockText, todayText, weekdayText } from './punchValues'
import { useMyExtraWork } from './useMyExtraWork'

/** A day in the month view takes the colours of its status. Ordinary days stay quiet, so the others stand out. */
const CELL = {
  success: { box: 'border bg-card hover:bg-success-soft/60', word: 'text-success' },
  warning: { box: 'bg-warning-soft', word: 'text-warning' },
  info: { box: 'bg-info-soft', word: 'text-info' },
  destructive: { box: 'bg-danger-soft', word: 'text-danger' },
  secondary: { box: 'bg-secondary', word: 'text-muted-foreground' },
  outline: { box: 'border border-dashed bg-card', word: 'text-muted-foreground' },
} as const

type View = 'calendar' | 'list'

/**
 * Me → My attendance: my days of a month, worked out from my punches. The totals and the calendar come first; the
 * chosen day stands beside them on a laptop and opens in a sheet on a smaller screen.
 */
export function MyAttendancePage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const wide = useWide()
  const [month, setMonth] = useState(currentMonth)
  const [view, setView] = useState<View>('calendar')
  const [today] = useState(() => todayText(new Date()))
  const [picked, setPicked] = useState('')
  // What the sheet shows: a day, or the form to ask for a day to be put right.
  const [sheet, setSheet] = useState<{ shows: 'day' | 'form'; date: string }>({ shows: 'form', date: today })
  const [open, setOpen] = useState(false)
  const { from, to } = monthRange(month)
  const days = useQuery({
    queryKey: ['me', 'attendance', month],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/attendance', { params: { query: { from, to } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const rows = (days.data ?? []).filter((d) => d.status !== 'NOT_EMPLOYED')
  const total = dayTotals(rows)
  const overtime = rows.reduce((sum, d) => sum + approvedOvertime(d), 0)
  const monthName = (style: 'long' | 'short') => new Date(`${month}-01T00:00:00`).toLocaleDateString(undefined, { month: style, year: 'numeric' })
  const fullDate = (date: string) => `${weekdayText(date)} ${formatDate(date, dateFormat)}`

  // Until a day is chosen, the panel beside the calendar shows the latest one.
  const chosen = rows.find((d) => d.date === picked) ?? rows.at(-1)
  const beside = wide && view === 'calendar'
  const inSheet = sheet.shows === 'day' ? rows.find((d) => d.date === sheet.date) : undefined
  const ask = (date: string) => {
    setSheet({ shows: 'form', date })
    setOpen(true)
  }
  const pick = (date: string) => {
    setPicked(date)
    if (beside) return
    setSheet({ shows: 'day', date })
    setOpen(true)
  }
  const askButton = (date: string) => (
    <Button size="lg" className="w-full shrink-0" onClick={() => ask(date)}>
      <PencilLine aria-hidden />
      {t('time.correction.ask')}
    </Button>
  )
  return (
    <div className="flex flex-col gap-5">
      <PageHeader
        title={t('time.attendance.my.title')}
        description={t('time.attendance.my.about')}
        action={
          // Beside the calendar the chosen day has this button.
          !(beside && chosen) && (
            <Button onClick={() => ask(today)}>
              <PencilLine aria-hidden />
              {t('time.correction.title')}
            </Button>
          )
        }
      />
      <ComingExtraWork timeFormat={timeFormat} dateFormat={dateFormat} />
      <div className={beside && chosen ? 'grid grid-cols-[minmax(0,1fr)_24rem] gap-5' : undefined}>
        <Card className="min-w-0 gap-0 overflow-hidden py-0">
          <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-3 px-3 py-3 sm:px-5">
            <div className="flex items-center gap-1">
              <Button variant="outline" size="icon" aria-label={t('time.attendance.previous')} onClick={() => setMonth(moveMonth(month, -1))}>
                <ChevronLeft aria-hidden className="rtl:rotate-180" />
              </Button>
              <h2 className="min-w-22 text-center text-base font-semibold sm:min-w-40 sm:text-lg">
                <span className="sm:hidden">{monthName('short')}</span>
                <span className="max-sm:hidden">{monthName('long')}</span>
              </h2>
              <Button variant="outline" size="icon" aria-label={t('time.attendance.next')} onClick={() => setMonth(moveMonth(month, 1))}>
                <ChevronRight aria-hidden className="rtl:rotate-180" />
              </Button>
            </div>
            <Segments<View>
              label={t('time.attendance.my.view')}
              items={[
                { key: 'calendar', label: t('time.attendance.my.calendar') },
                { key: 'list', label: t('time.attendance.my.list') },
              ]}
              value={view}
              onChange={setView}
            />
          </div>
          {days.isPending && (
            <div role="status" aria-label={t('app.loading')} className="border-t p-5">
              <Skeleton className="h-96 w-full" />
            </div>
          )}
          {days.isError && (
            <p role="alert" className="border-t p-5">
              {t('error.unknown')}
            </p>
          )}
          {days.isSuccess && (
            <>
              {/* The lines between the totals are the background showing through, so they fit any number of rows. */}
              <dl className={`grid grid-cols-6 gap-px border-y bg-border ${total.leave > 0 ? 'sm:grid-cols-[repeat(5,minmax(0,1fr))_minmax(0,1.45fr)]' : 'sm:grid-cols-[repeat(4,minmax(0,1fr))_minmax(0,1.45fr)]'}`}>
                <Total label={t('time.attendance.summary.present')} value={String(total.present)} look="bg-success" />
                <Total label={t('time.attendance.summary.half')} value={String(total.half)} look="bg-warning" />
                <Total label={t('time.attendance.summary.absent')} value={String(total.absent)} look="bg-danger" />
                {total.leave > 0 && <Total label={t('time.attendance.summary.leave')} value={String(total.leave)} look="bg-info" />}
                <Total half={total.leave === 0} label={t('time.attendance.summary.late')} value={String(rows.filter((d) => d.lateMinutes > 0).length)} look="bg-highlight" />
                <Total half={total.leave === 0} label={t('time.attendance.summary.overtime')} value={minutesText(overtime)} look="bg-primary" />
              </dl>
              {view === 'calendar' && (
                <div className="p-2 sm:p-4">
                  <table className="w-full table-fixed border-separate border-spacing-1 sm:border-spacing-1.5">
                    <caption className="sr-only">{monthName('long')}</caption>
                    <thead>
                      <tr>
                        {[2, 3, 4, 5, 6, 7, 8].map((d) => (
                          <th key={d} scope="col" className="pb-1 text-xs font-medium text-muted-foreground sm:ps-2.5 sm:text-start">
                            {weekdayText(`2023-01-0${d}`)}
                          </th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {calendarWeeks(month, rows).map((week, i) => (
                        <tr key={i}>
                          {week.map((cell, d) => (
                            <td key={d} className="p-0">
                              {cell && (
                                <CalendarDay
                                  cell={cell}
                                  today={cell.date === today}
                                  chosen={beside && cell.date === chosen?.date}
                                  name={fullDate(cell.date)}
                                  open={() => pick(cell.date)}
                                />
                              )}
                            </td>
                          ))}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  <p className="px-1 pt-2 text-xs text-muted-foreground sm:hidden">{t('time.attendance.legend')}</p>
                </div>
              )}
              {view === 'list' && rows.length > 0 && <DayList days={[...rows].reverse()} timeFormat={timeFormat} fullDate={fullDate} open={pick} />}
              {rows.length === 0 && (
                <div className={view === 'calendar' ? 'px-4 pb-4' : 'p-4'}>
                  <EmptyState icon={CalendarDays}>{t('time.attendance.my.none')}</EmptyState>
                </div>
              )}
            </>
          )}
        </Card>
        {beside && chosen && (
          // The panel takes the calendar's height; a long list of punches scrolls inside it.
          <div className="relative">
            <Card className="absolute inset-0 gap-4 overflow-hidden pt-4 pb-0">
              <h2 className="px-5 text-lg leading-snug font-semibold tabular-nums">
                {weekdayText(chosen.date, 'long')}, {formatDate(chosen.date, dateFormat)}
              </h2>
              <MyDay key={chosen.date} day={chosen} timeFormat={timeFormat} action={askButton(chosen.date)} />
            </Card>
          </div>
        )}
      </div>

      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{inSheet ? fullDate(inSheet.date) : t('time.correction.title')}</SheetTitle>
          </SheetHeader>
          {inSheet ? (
            <>
              <MyDay day={inSheet} timeFormat={timeFormat} />
              {/* Always in sight, however long the list of punches is. */}
              <div className="sticky bottom-0 z-10 mt-auto border-t bg-background px-5 py-4">{askButton(inSheet.date)}</div>
            </>
          ) : (
            <CorrectionForm key={sheet.date} date={sheet.date} close={() => setOpen(false)} />
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}

/** One day of the month view. A day with a result is a button in the colours of its status, with the word where there is room. */
function CalendarDay({ cell, today, chosen, name, open }: { cell: NonNullable<Cell>; today: boolean; chosen: boolean; name: string; open: () => void }) {
  const { t } = useTranslation()
  const { date, day } = cell
  const box = 'relative flex h-13 w-full flex-col items-center justify-center gap-0.5 rounded-lg sm:h-17 sm:items-start sm:justify-between sm:p-2'
  const number = (
    <span className={`text-sm leading-6 font-semibold tabular-nums ${today ? 'min-w-6 rounded-full bg-primary px-1 text-center text-primary-foreground' : ''}`}>{Number(date.slice(8))}</span>
  )
  if (!day || day.status === 'NOT_EMPLOYED') return <div className={`${box} text-muted-foreground/70`}>{number}</div>
  const look = CELL[statusLook[day.status].variant]
  const word = t(`time.attendance.status.${day.status}`)
  const marks = [day.lateMinutes > 0 && t('time.attendance.late', { time: minutesText(day.lateMinutes) }), day.requestWaiting && t('time.attendance.requestWaiting')].filter(Boolean)
  return (
    <button
      type="button"
      aria-label={[name, word, ...marks].join(', ')}
      aria-pressed={chosen || undefined}
      className={`${box} outline-none transition-[filter,background-color] hover:brightness-97 focus-visible:ring-2 focus-visible:ring-ring ${look.box} ${chosen ? 'ring-2 ring-primary' : ''}`}
      onClick={open}
    >
      {number}
      <span className={`text-[11px] leading-tight font-semibold sm:hidden ${look.word}`}>{statusLook[day.status].short}</span>
      <span className={`max-w-full text-start text-[11px] leading-tight font-medium max-sm:hidden 2xl:text-xs ${look.word}`}>{word}</span>
      {marks.length > 0 && (
        <span className="absolute end-1 top-1 flex items-center gap-1 sm:end-2 sm:top-2.5">
          {day.requestWaiting && <Hourglass className="size-3 text-warning" />}
          {day.lateMinutes > 0 && <span className="size-2 rounded-full bg-highlight" />}
        </span>
      )}
    </button>
  )
}

/** The same days as lines, the latest on top. A line opens its day. */
function DayList({ days, timeFormat, fullDate, open }: { days: DayView[]; timeFormat: TimeFormat; fullDate: (date: string) => string; open: (date: string) => void }) {
  const { t } = useTranslation()
  const columns = 'xl:grid xl:grid-cols-[9rem_5.5rem_5.5rem_5.5rem_minmax(0,1fr)_1rem] xl:items-center xl:gap-4'
  const clock = (d: DayView, instant?: string) => (instant ? clockText(instant, d.timeZone ?? 'UTC', timeFormat) : '–')
  return (
    <>
      <div aria-hidden className={`${columns} hidden border-b bg-muted/60 px-5 py-2.5 text-xs font-medium text-muted-foreground`}>
        <span>{t('time.correction.date')}</span>
        <span>{t('time.attendance.my.firstIn')}</span>
        <span>{t('time.attendance.my.lastOut')}</span>
        <span>{t('time.attendance.hr.col.worked')}</span>
        <span>{t('time.attendance.hr.col.status')}</span>
      </div>
      <ul className="divide-y">
        {days.map((d) => (
          <li key={d.date} className={`${columns} relative flex flex-wrap items-center gap-x-3 gap-y-1.5 py-3 ps-4 pe-10 text-sm transition-colors hover:bg-accent/40 xl:px-5`}>
            {/* The button covers the whole line. */}
            <button
              type="button"
              className="text-start font-semibold tabular-nums outline-none after:absolute after:inset-0 focus-visible:after:ring-2 focus-visible:after:ring-ring focus-visible:after:ring-inset"
              onClick={() => open(d.date)}
            >
              {fullDate(d.date)}
            </button>
            <span className="tabular-nums max-xl:hidden">{clock(d, d.firstIn)}</span>
            <span className="tabular-nums max-xl:hidden">{clock(d, d.lastOut)}</span>
            <span className="tabular-nums max-xl:hidden">{d.workedMinutes > 0 ? minutesText(d.workedMinutes) : '–'}</span>
            <DayBadges day={d} />
            {(d.firstIn || d.lastOut) && (
              <div className="basis-full xl:hidden">
                <DayTimes day={d} timeFormat={timeFormat} />
              </div>
            )}
            <ChevronRight aria-hidden className="absolute end-4 size-4 text-muted-foreground max-xl:top-1/2 max-xl:-translate-y-1/2 xl:static rtl:rotate-180" />
          </li>
        ))}
      </ul>
    </>
  )
}

/** Extra work I was asked to do and have not answered, or accepted and is still to come; nothing when there is none. */
function ComingExtraWork({ timeFormat, dateFormat }: { timeFormat: TimeFormat; dateFormat: DateFormat }) {
  const { t } = useTranslation()
  const work = useMyExtraWork().data?.filter((w) => w.status === 'WAITING' || w.status === 'ACCEPTED').reverse()
  if (!work?.length) return null
  return (
    <Card className="flex-row items-start gap-3 px-4 py-3 text-sm sm:px-5">
      <AlarmClockPlus aria-hidden className="mt-0.5 size-4 shrink-0 text-primary" />
      <div className="min-w-0">
        <h2 className="font-sans font-semibold">{t('time.extra.mine')}</h2>
        <ul className="mt-1 flex flex-col gap-1.5">
          {work.map((w) => (
            <li key={w.id} className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <Link to={`/me/extra-work?open=${w.id}`} className="font-medium text-primary underline-offset-4 hover:underline">
                {`${kindText(t, w)}, ${planOf(t, w, dateFormat, timeFormat)}`}
              </Link>
              <Badge variant={statusLooks[w.status]}>{t(`time.extra.status.${w.status}`)}</Badge>
            </li>
          ))}
        </ul>
      </div>
    </Card>
  )
}

function Total({ label, value, look, half }: { label: string; value: string; look: string; half?: boolean }) {
  return (
    <div className={`flex min-w-0 flex-col-reverse justify-end bg-card px-3 py-2.5 sm:col-span-1 sm:px-4 sm:py-3 ${half ? 'col-span-3' : 'col-span-2'}`}>
      <dt className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <span aria-hidden className={`size-2 shrink-0 rounded-full ${look}`} />
        <span className="min-w-0">{label}</span>
      </dt>
      <dd className="font-display text-xl leading-tight font-bold tracking-tight whitespace-nowrap tabular-nums sm:text-2xl">{value}</dd>
    </div>
  )
}
