import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronDown, LogIn, LogOut, type LucideIcon, MapPin } from 'lucide-react'
import { type ReactNode, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { MonthGrid } from '../../components/MonthGrid'
import { PageHeader } from '../../components/PageHeader'
import { formatDate, type TimeFormat } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { blockedText, Refused, refusedText } from './refusal'
import { addDays, byDay, clockText, newestFirst, nextKind, punchSpan, weekdayText, whereAmI, type Place, type PunchView } from './punchValues'

/** Me → Punch in and out: the time now at my branch, the button for the next punch, and my latest punches. */
export function PunchPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const today = useQuery({
    queryKey: ['punch', 'today'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/punches/today')
      if (!data) throw new Error(String(response.status))
      return data
    },
    refetchInterval: 60_000,
  })
  const day = today.data?.date
  const recent = useQuery({
    queryKey: ['punch', 'recent', day],
    enabled: !!day,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/me/punches', { params: { query: { from: addDays(day!, -6), to: addDays(day!, 1) } } })
      return data ?? []
    },
  })
  // The clock follows the server's time, so a wrong phone clock changes nothing.
  const skew = today.data ? Date.parse(today.data.now) - today.dataUpdatedAt : 0
  const [tick, setTick] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setTick(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const [status, setStatus] = useState<'idle' | 'locating'>('idle')
  const [note, setNote] = useState<{ text: string; warning?: boolean }>()
  const send = useMutation({
    mutationFn: async (kind: 'IN' | 'OUT') => {
      let place: Place | undefined
      if (today.data?.gpsRequired) {
        setStatus('locating')
        try {
          place = await whereAmI()
        } finally {
          setStatus('idle')
        }
      }
      const { data, error, response } = await api.POST('/api/v1/me/punches', { body: { kind, ...place } })
      if (!data) throw errorCode(error) === 'unknown' ? new Error(String(response.status)) : new Refused(error)
      return data
    },
    onSuccess: (result) => {
      const time = clockText(result.punch.punchedAt, result.punch.timeZone, timeFormat)
      toast.success(t(result.punch.kind === 'IN' ? 'time.punch.savedIn' : 'time.punch.savedOut', { time }))
      setNote(
        result.warning && result.warningAt
          ? { text: t(`time.punch.warning.${result.warning}`, { time: clockText(result.warningAt, result.punch.timeZone, timeFormat) }), warning: true }
          : undefined,
      )
    },
    onError: (error) => {
      const code = error.message
      setNote({ text: code.startsWith('time.punch.gps.') ? t(code) : refusedText(t, error, dateFormat), warning: true })
    },
    onSettled: () => Promise.all([queryClient.invalidateQueries({ queryKey: ['punch'] }), queryClient.invalidateQueries({ queryKey: ['me'] })]),
  })
  const data = today.data
  const punches = data?.punches ?? []
  const expected = nextKind(punches)
  const latest = punches.filter((p) => !p.cancelled).at(-1)
  const busy = send.isPending
  const [all, setAll] = useState(false)
  const earlier = (recent.data ?? []).filter((p) => !punches.some((q) => q.id === p.id))
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('time.punch.title')} description={t('time.punch.about')} />
      {today.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-40 w-full" />
        </div>
      )}
      {today.isError && <p role="alert">{t('error.unknown')}</p>}
      {data && (
        <>
          <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_20rem] xl:grid-cols-[minmax(0,1fr)_24rem]">
            <div className="flex min-w-0 flex-col gap-5">
              <Card className="relative flex-1 justify-center gap-7 overflow-hidden border-0 bg-rail px-5 py-8 text-center text-white sm:px-8 sm:py-10 lg:min-h-96">
                <MonthGrid today={false} className="absolute -end-6 -top-4 h-[130%] opacity-50" />
                <div className="relative flex flex-col items-center gap-2">
                  {data.timeZone ? (
                    <>
                      <p className="text-sm text-rail-foreground">
                        {weekdayText(data.date, 'long')}, {formatDate(data.date, dateFormat)} · {data.branchName}
                      </p>
                      <p className="font-display text-[min(3rem,12.5vw)] leading-tight font-bold tracking-tight whitespace-nowrap tabular-nums sm:text-6xl lg:text-5xl xl:text-6xl" dir="ltr" aria-label={t('time.punch.timeNow')}>
                        {clockText(new Date(tick + skew), data.timeZone, timeFormat, true)}
                      </p>
                    </>
                  ) : (
                    <p className="text-sm text-rail-foreground">{t('time.punch.noClock')}</p>
                  )}
                  {latest && (
                    <p className="flex items-center gap-2 text-sm font-medium">
                      <span aria-hidden className={`size-2 rounded-full ${latest.kind === 'IN' ? 'bg-highlight' : 'bg-white/50'}`} />
                      {t(latest.kind === 'IN' ? 'time.punch.savedIn' : 'time.punch.savedOut', { time: clockText(latest.punchedAt, latest.timeZone, timeFormat) })}
                    </p>
                  )}
                </div>
                {!data.blocked && (
                  <div className="relative mx-auto flex w-full max-w-xl flex-col gap-3">
                    <div className="grid gap-3 sm:grid-cols-2">
                      <PunchButton icon={LogIn} next={expected === 'IN'} disabled={busy} onClick={() => send.mutate('IN')}>
                        {t('time.punch.in')}
                      </PunchButton>
                      <PunchButton icon={LogOut} next={expected === 'OUT'} disabled={busy} onClick={() => send.mutate('OUT')}>
                        {t('time.punch.out')}
                      </PunchButton>
                    </div>
                    {busy && (
                      <p role="status" className="text-sm text-rail-foreground">
                        {t(status === 'locating' ? 'time.punch.locating' : 'time.punch.saving')}
                      </p>
                    )}
                    {note && (
                      <p role={note.warning ? 'alert' : 'status'} className={`rounded-lg px-4 py-3 text-sm font-medium ${note.warning ? 'bg-warning-soft text-warning' : 'bg-success-soft text-success'}`}>
                        {note.text}
                      </p>
                    )}
                    {data.gpsRequired && (
                      <p className="flex items-start gap-2 text-start text-sm text-rail-foreground">
                        <MapPin aria-hidden className="mt-0.5 size-4 shrink-0" />
                        {t('time.punch.gpsNeeded', { metres: data.radiusMetres })}
                      </p>
                    )}
                  </div>
                )}
              </Card>
              {data.blocked && (
                <Card className="gap-1 border-warning/25 bg-warning-soft p-5 text-warning" role="alert">
                  <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.punch.blockedTitle')}</h2>
                  <p className="text-sm">{blockedText(t, data.blocked, data.startsOn, dateFormat)}</p>
                </Card>
              )}
            </div>
            {/* Beside the clock the list takes the clock's height, and a long one scrolls. */}
            <div className="min-w-0 lg:relative">
              <Card className="gap-0 overflow-hidden py-0 lg:absolute lg:inset-0">
                <h2 className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">{t('time.punch.todayTitle')}</h2>
                {punches.length === 0 ? (
                  <p className="px-5 py-8 text-center text-sm text-muted-foreground">{t('time.punch.none')}</p>
                ) : (
                  <div className="min-h-0 px-5 py-1.5 lg:overflow-y-auto">
                    <PunchList punches={punches} timeFormat={timeFormat} most={all ? undefined : SHORT_LIST} />
                    {!all && punches.length > SHORT_LIST && (
                      <Button variant="ghost" className="my-1.5 w-full" onClick={() => setAll(true)}>
                        {t('time.punch.showAll', { count: punches.length })}
                      </Button>
                    )}
                  </div>
                )}
              </Card>
            </div>
          </div>
          {earlier.length > 0 && (
            <Card className="gap-0 overflow-hidden py-0">
              <h2 className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">{t('time.punch.recentTitle')}</h2>
              <div aria-hidden className={`${EARLIER} border-b bg-muted/60 py-2.5 text-xs font-medium text-muted-foreground max-sm:hidden`}>
                <span>{t('time.correction.date')}</span>
                <span>{t('time.attendance.my.firstIn')}</span>
                <span>{t('time.attendance.my.lastOut')}</span>
                <span>{t('time.attendance.my.punches')}</span>
              </div>
              <ul className="divide-y">
                {byDay(earlier).map(([date, list]) => (
                  <li key={date}>
                    <EarlierDay date={`${weekdayText(date)} ${formatDate(date, dateFormat)}`} punches={list} timeFormat={timeFormat} />
                  </li>
                ))}
              </ul>
            </Card>
          )}
        </>
      )}
    </div>
  )
}

/** How many of today's punches show before "Show all". */
const SHORT_LIST = 6
/** The columns of "Earlier days", the same for the headings and each day. */
const EARLIER = 'grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 px-5 sm:grid-cols-[11rem_minmax(0,1fr)_minmax(0,1fr)_minmax(0,1fr)_1rem]'

/** One of the two punch buttons on the dark card; the one that comes next stands out. */
function PunchButton({ icon: Icon, next, children, ...button }: { icon: LucideIcon; next: boolean; disabled: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <Button
      size="lg"
      variant="outline"
      className={`h-16 text-lg pointer-coarse:h-16 [&_svg]:size-5! ${
        next
          ? 'border-transparent bg-highlight text-highlight-foreground hover:border-transparent hover:bg-highlight/90 hover:text-highlight-foreground'
          : 'border-white/30 bg-white/8 text-white hover:border-white/50 hover:bg-white/15 hover:text-white'
      }`}
      {...button}
    >
      <Icon aria-hidden />
      {children}
    </Button>
  )
}

/** One earlier day on a line: first in, last out and how many punches. It opens to show each of them. */
function EarlierDay({ date, punches, timeFormat }: { date: string; punches: PunchView[]; timeFormat: TimeFormat }) {
  const { t } = useTranslation()
  const span = punchSpan(punches)
  const clock = (p?: PunchView) => (p ? clockText(p.punchedAt, p.timeZone, timeFormat) : '–')
  return (
    <details className="group">
      <summary className={`${EARLIER} no-arrow py-3.5 text-sm tabular-nums transition-colors hover:bg-accent/40`}>
        <span className="font-semibold">{date}</span>
        <ChevronDown aria-hidden className="size-4 text-muted-foreground transition-transform group-open:rotate-180 sm:order-last" />
        <span className="text-muted-foreground max-sm:col-span-2 sm:hidden">
          {clock(span.firstIn)} → {clock(span.lastOut)} · {t('time.punch.count', { count: span.count })}
        </span>
        <span className="max-sm:hidden">{clock(span.firstIn)}</span>
        <span className="max-sm:hidden">{clock(span.lastOut)}</span>
        <span className="max-sm:hidden">{span.count}</span>
      </summary>
      <div className="border-t bg-muted/40 px-5 py-1.5">
        <PunchList punches={punches} timeFormat={timeFormat} />
      </div>
    </details>
  )
}

/** A list of punches, the latest on top: in or out, the time on the branch's clock, where from, and whether it was cancelled. */
export function PunchList({ punches, timeFormat, most }: { punches: PunchView[]; timeFormat: TimeFormat; most?: number }) {
  const { t } = useTranslation()
  return (
    <ul className="divide-y">
      {newestFirst(punches).slice(0, most).map((p) => {
        const Icon = p.kind === 'IN' ? LogIn : LogOut
        const colours = p.cancelled ? 'bg-secondary text-muted-foreground' : p.kind === 'IN' ? 'bg-success-soft text-success' : 'bg-info-soft text-info'
        return (
          <li key={p.id} className={`flex items-start gap-3 py-2.5 ${p.cancelled ? 'text-muted-foreground' : ''}`}>
            <span aria-hidden className={`grid size-8 shrink-0 place-items-center rounded-lg ${colours}`}>
              <Icon className="size-4" />
            </span>
            <span className="flex min-w-0 flex-1 flex-wrap items-center gap-x-2 gap-y-0.5 pt-1 text-sm">
              <span className="min-w-8">{t(`time.punch.kind.${p.kind}`)}</span>
              <span className={`text-base leading-6 font-semibold tabular-nums ${p.cancelled ? 'line-through' : ''}`}>{clockText(p.punchedAt, p.timeZone, timeFormat)}</span>
              {p.cancelled && <Badge variant="outline">{t('time.punch.cancelled')}</Badge>}
              <span className="ms-auto text-muted-foreground">{t(`time.punch.source.${p.source}`)}</span>
              {p.reason && <span className="basis-full text-muted-foreground">{t('time.punch.addedBecause', { reason: p.reason })}</span>}
              {p.cancelReason && <span className="basis-full text-muted-foreground">{t('time.punch.cancelledBecause', { reason: p.cancelReason })}</span>}
            </span>
          </li>
        )
      })}
    </ul>
  )
}
