import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { LogIn, LogOut, MapPin } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { addDays, clockText, nextKind, whereAmI, type Place, type PunchView } from './punchValues'
import { MonthGrid } from '../../components/MonthGrid'

/** Me → Punch in and out: the time now at my branch, one big button, and today's punches. */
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
      if (!data) throw new Error(errorCode(error) === 'unknown' ? String(response.status) : errorCode(error))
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
      setNote({ text: code.startsWith('time.punch.gps.') ? t(code) : t(`error.${code}`, t('error.unknown')), warning: true })
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['punch'] }),
  })
  const data = today.data
  const punches = data?.punches ?? []
  const expected = nextKind(punches)
  const busy = send.isPending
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
          <Card className="relative items-center gap-2 overflow-hidden border-0 bg-rail px-6 py-10 text-center text-white sm:py-12">
            <MonthGrid today={false} className="absolute -end-6 -top-4 h-[180%] sm:end-4" />
            {data.timeZone ? (
              <>
                <p className="relative font-display text-[min(3rem,12.5vw)] font-bold tracking-tight tabular-nums sm:text-6xl" aria-label={t('time.punch.timeNow')}>
                  {clockText(new Date(tick + skew), data.timeZone, timeFormat, true)}
                </p>
                <p className="relative text-sm text-rail-foreground">
                  {formatDate(data.date, dateFormat)} · {data.branchName}
                </p>
              </>
            ) : (
              <p className="relative text-sm text-rail-foreground">{t('time.punch.noClock')}</p>
            )}
          </Card>
          {data.blocked ? (
            <Card className="gap-1 border-warning/25 bg-warning-soft p-5 text-warning" role="alert">
              <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.punch.blockedTitle')}</h2>
              <p className="text-sm">{t(`error.${data.blocked}`, t('error.unknown'))}</p>
            </Card>
          ) : (
            <div className="flex flex-col gap-3">
              {data.gpsRequired && (
                <p className="flex items-start gap-2 text-sm text-muted-foreground">
                  <MapPin aria-hidden className="mt-0.5 size-4 shrink-0" />
                  {t('time.punch.gpsNeeded', { metres: data.radiusMetres })}
                </p>
              )}
              <div className="grid gap-3 sm:grid-cols-2">
                <Button size="lg" className="h-16 text-lg pointer-coarse:h-16 [&_svg]:size-5!" variant={expected === 'IN' ? 'default' : 'outline'} disabled={busy} onClick={() => send.mutate('IN')}>
                  <LogIn aria-hidden />
                  {t('time.punch.in')}
                </Button>
                <Button size="lg" className="h-16 text-lg pointer-coarse:h-16 [&_svg]:size-5!" variant={expected === 'OUT' ? 'default' : 'outline'} disabled={busy} onClick={() => send.mutate('OUT')}>
                  <LogOut aria-hidden />
                  {t('time.punch.out')}
                </Button>
              </div>
              {status === 'locating' && <p role="status" className="text-sm text-muted-foreground">{t('time.punch.locating')}</p>}
              {busy && status !== 'locating' && <p role="status" className="text-sm text-muted-foreground">{t('time.punch.saving')}</p>}
              {note && (
                <p role={note.warning ? 'alert' : 'status'} className={`rounded-lg px-4 py-3 text-sm font-medium ${note.warning ? 'bg-warning-soft text-warning' : 'bg-success-soft text-success'}`}>
                  {note.text}
                </p>
              )}
            </div>
          )}
          <Card className="gap-3 p-5">
            <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.punch.todayTitle')}</h2>
            {punches.length === 0 ? <p className="text-sm text-muted-foreground">{t('time.punch.none')}</p> : <PunchList punches={punches} timeFormat={timeFormat} />}
          </Card>
          {earlier.length > 0 && (
            <Card className="gap-3 p-5">
              <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.punch.recentTitle')}</h2>
              <PunchList punches={earlier} timeFormat={timeFormat} withDay dateFormat={dateFormat} />
            </Card>
          )}
        </>
      )}
    </div>
  )
}

/** A short list of punches: kind, time on the branch's clock, where from, and whether it was cancelled. */
export function PunchList({ punches, timeFormat, withDay, dateFormat }: { punches: PunchView[]; timeFormat: 'H12' | 'H24'; withDay?: boolean; dateFormat?: 'DAY_MONTH_YEAR' | 'MONTH_DAY_YEAR' | 'YEAR_MONTH_DAY' | 'DAY_MONTH_NAME_YEAR' }) {
  const { t } = useTranslation()
  return (
    <ul className="flex flex-col divide-y">
      {punches.map((p) => (
        <li key={p.id} className={`flex flex-wrap items-center gap-x-3 gap-y-1 py-2 ${p.cancelled ? 'text-muted-foreground' : ''}`}>
          <Badge variant={p.kind === 'IN' ? 'success' : 'info'}>{t(`time.punch.kind.${p.kind}`)}</Badge>
          <span className={`font-medium tabular-nums ${p.cancelled ? 'line-through' : ''}`}>
            {withDay && dateFormat ? `${formatDate(p.businessDate, dateFormat)} · ` : ''}
            {clockText(p.punchedAt, p.timeZone, timeFormat)}
          </span>
          <span className="text-sm text-muted-foreground">{t(`time.punch.source.${p.source}`)}</span>
          {p.cancelled && <Badge variant="outline">{t('time.punch.cancelled')}</Badge>}
          {p.reason && <span className="basis-full text-sm text-muted-foreground">{t('time.punch.addedBecause', { reason: p.reason })}</span>}
          {p.cancelReason && <span className="basis-full text-sm text-muted-foreground">{t('time.punch.cancelledBecause', { reason: p.cancelReason })}</span>}
        </li>
      ))}
    </ul>
  )
}
