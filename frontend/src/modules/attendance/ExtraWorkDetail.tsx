import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { minutesText } from './attendanceValues'
import { kindText, planOf, refusal, resultOf, statusLooks, useExtraWorkChanged } from './extraWork'
import { Refused } from './refusal'
import { ExtraWorkForm } from './ExtraWorkForm'
import { clockText } from './punchValues'

type Detail = components['schemas']['ExtraWorkDetail']
/** What is being written down: a reason for declining, cancelling or rejecting, or other times. */
type Doing = 'decline' | 'cancel' | 'reject' | 'change'
type Act = { path: 'answer'; accept: boolean; note?: string } | { path: 'cancel'; reason?: string } | { path: 'decide'; approve: boolean; reason?: string }

/** One request for extra work, opened: the plan, the real times, what it comes to, what happened, and what I can do. */
export function ExtraWorkDetail({ id, mine, close }: { id: string; mine?: boolean; close: () => void }) {
  const { t } = useTranslation()
  const detail = useQuery({
    queryKey: ['extra-work', id],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/attendance/extra-work/{id}', { params: { path: { id } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  if (detail.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="px-5">
        <Skeleton className="h-64 w-full" />
      </div>
    )
  }
  if (detail.isError) {
    return (
      <p role="alert" className="px-5 text-sm">
        {t('time.extra.notFound')}
      </p>
    )
  }
  return <Opened detail={detail.data} mine={mine} close={close} />
}

function Opened({ detail, mine, close }: { detail: Detail; mine?: boolean; close: () => void }) {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  const dateFormat = settings?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings?.timeFormat ?? 'H24'
  const changed = useExtraWorkChanged()
  const [doing, setDoing] = useState<Doing>()
  const [reason, setReason] = useState('')
  const [benefit, setBenefit] = useState<'' | 'COMP_OFF' | 'EXTRA_PAY'>('')
  const [problem, setProblem] = useState('')
  const work = detail.work
  const zone = detail.timeZone ?? 'UTC'
  const act = useMutation({
    mutationFn: async (what: Act) => {
      const params = { path: { id: work.id } }
      const { error, response } =
        what.path === 'answer'
          ? await api.POST('/api/v1/attendance/extra-work/{id}/answer', { params, body: { accept: what.accept, benefit: what.accept ? benefit || undefined : undefined, note: what.note } })
          : what.path === 'cancel'
            ? await api.POST('/api/v1/attendance/extra-work/{id}/cancel', { params, body: { reason: what.reason } })
            : await api.POST('/api/v1/attendance/extra-work/{id}/decide', { params, body: { approve: what.approve, reason: what.reason } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async (_, what) => {
      toast.success(t(what.path === 'answer' ? (what.accept ? 'time.extra.accepted' : 'time.extra.declined') : what.path === 'cancel' ? 'time.extra.cancelled' : 'time.attendance.hr.saved'))
      setDoing(undefined)
      setReason('')
      setProblem('')
      await changed()
    },
    onError: async (error) => {
      setProblem(refusal(t, error, dateFormat))
      await changed() // somebody else may have changed it in the meantime
    },
  })
  if (doing === 'change') {
    return <ExtraWorkForm work={work} close={() => setDoing(undefined)} done={close} />
  }
  const chooses = work.benefit === 'EMPLOYEE_CHOOSES'
  const start = (what: Doing) => {
    setDoing(what)
    setReason('')
    setProblem('')
  }
  const accept = () => {
    if (chooses && !benefit) return setProblem(t('error.extra.choose'))
    setProblem('')
    act.mutate({ path: 'answer', accept: true })
  }
  const sendReason = () => {
    const text = reason.trim()
    if (doing === 'cancel') return act.mutate({ path: 'cancel', reason: text || undefined })
    if (text.length < 3) return setProblem(t(doing === 'decline' ? 'error.extra.decline-reason' : 'error.extra.reason'))
    act.mutate(doing === 'decline' ? { path: 'answer', accept: false, note: text } : { path: 'decide', approve: false, reason: text })
  }
  const dayOf = (at: string) => new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(at))
  const facts: [string, string | undefined][] = [
    [t('time.extra.person'), mine ? undefined : `${work.employeeName} (${work.employeeNumber})`],
    [t('time.extra.planned'), planOf(t, work, dateFormat, timeFormat)],
    [t('time.extra.reason'), work.reason],
    [t('time.extra.askedBy'), detail.askedBy],
    [t('time.extra.earns'), work.benefit && t(`time.extra.benefit.${work.benefit}`)],
    [t('time.extra.answerNote'), work.answerNote],
  ]
  const punches = detail.punches.map((p) => `${t(`time.extra.punch.${p.kind}`)} ${clockText(p.at, zone, timeFormat)}`).join(' · ')
  const begun = work.workedMinutes > 0 || work.state !== 'PLANNED'
  return (
    <div className="flex flex-1 flex-col gap-5 px-5 pb-6 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-semibold">{kindText(t, work)}</span>
        <Badge variant={statusLooks[work.status]}>{t(`time.extra.status.${work.status}`)}</Badge>
      </div>
      <Facts rows={facts} />
      {begun && (
        <section className="flex flex-col gap-2">
          <h3 className="font-semibold">{t('time.extra.real')}</h3>
          <Facts
            rows={[
              [t('time.extra.punches'), punches || t('time.correction.noPunches')],
              [t('time.extra.workedHours'), minutesText(work.workedMinutes)],
              [t('time.extra.inPlan'), work.kind === 'EXTRA_SHIFT' ? undefined : minutesText(work.countedMinutes)],
              [t('time.extra.comesTo'), work.state === 'WORKED' ? resultOf(t, work) : undefined],
              [t('time.extra.notCounted'), work.overLimitMinutes > 0 ? t('time.attendance.overLimit', { time: minutesText(work.overLimitMinutes) }) : undefined],
            ]}
          />
        </section>
      )}
      {work.status === 'DAY_CHANGED' && <p className="rounded-lg bg-warning-soft px-4 py-3">{t('time.extra.dayChanged')}</p>}

      {detail.canAnswer && !doing && (
        <section className="flex flex-col gap-3 rounded-lg border bg-muted/40 p-4">
          <p>{t(mine ? 'time.extra.askMine' : 'time.extra.askFor')}</p>
          {chooses && (
            <SelectField label={`${t('time.extra.choose')} *`} value={benefit} onChange={(e) => { setBenefit(e.target.value as typeof benefit); setProblem('') }}>
              <option value="">{t('time.extra.chooseOne')}</option>
              <option value="COMP_OFF">{t('time.extra.benefit.COMP_OFF')}</option>
              <option value="EXTRA_PAY">{t('time.extra.benefit.EXTRA_PAY')}</option>
            </SelectField>
          )}
          <div className="flex flex-wrap gap-2">
            <Button disabled={act.isPending} onClick={accept}>
              {t('time.extra.accept')}
            </Button>
            <Button variant="outline" disabled={act.isPending} onClick={() => start('decline')}>
              {t('time.extra.decline')}
            </Button>
          </div>
        </section>
      )}
      {detail.canDecide && !doing && (
        <section className="flex flex-col gap-3 rounded-lg border bg-muted/40 p-4">
          <p>{t('time.attendance.hr.decide.about.extra')}</p>
          <div className="flex flex-wrap gap-2">
            <Button disabled={act.isPending} onClick={() => act.mutate({ path: 'decide', approve: true })}>
              {t('time.extra.confirm')}
            </Button>
            <Button variant="outline" disabled={act.isPending} onClick={() => start('reject')}>
              {t('time.attendance.hr.decide.reject')}
            </Button>
          </div>
        </section>
      )}
      {doing && (
        <section className="flex flex-col gap-3 rounded-lg border bg-muted/40 p-4">
          {doing === 'cancel' && <p>{t('time.extra.cancelAbout')}</p>}
          <Field label={t(`time.extra.why.${doing}`)} maxLength={500} value={reason} onChange={(e) => { setReason(e.target.value); setProblem('') }} />
          <div className="flex flex-wrap gap-2">
            <Button variant={doing === 'cancel' ? 'destructive' : 'default'} disabled={act.isPending} onClick={sendReason}>
              {t(doing === 'decline' ? 'time.extra.decline' : doing === 'cancel' ? 'time.extra.cancel' : 'time.attendance.hr.decide.reject')}
            </Button>
            <Button variant="outline" onClick={() => { setDoing(undefined); setProblem('') }}>
              {t('time.extra.back')}
            </Button>
          </div>
        </section>
      )}
      {problem && (
        <p role="alert" className="font-medium text-destructive">
          {problem}
        </p>
      )}

      <section className="flex flex-col gap-2">
        <h3 className="font-semibold">{t('time.extra.history')}</h3>
        <ol className="flex flex-col gap-3 border-s ps-4">
          {[...detail.history].reverse().map((e, i) => (
            <li key={i}>
              <p className="font-medium">{e.by ? t(`time.extra.event.${e.action}`, { name: e.by }) : t(`time.extra.eventByApp.${e.action}`)}</p>
              <p className="text-xs text-muted-foreground tabular-nums">
                {formatDate(dayOf(e.at), dateFormat)}, {clockText(e.at, zone, timeFormat)}
              </p>
              {e.details && <p className="break-words text-muted-foreground">{e.details}</p>}
              {e.note && <p className="break-words">{e.note}</p>}
            </li>
          ))}
        </ol>
      </section>
      {(detail.canChange || detail.canCancel) && !doing && (
        <div className="mt-auto flex flex-wrap gap-2">
          {detail.canChange && (
            <Button variant="outline" onClick={() => start('change')}>
              {t('time.extra.change')}
            </Button>
          )}
          {detail.canCancel && (
            <Button variant="outline" onClick={() => start('cancel')}>
              {t('time.extra.cancel')}
            </Button>
          )}
        </div>
      )}
    </div>
  )
}

/** Labels with their values; a row without a value is left out. */
function Facts({ rows }: { rows: [string, string | undefined | null | false | ''][] }) {
  return (
    <dl className="flex flex-col gap-3 rounded-lg border bg-muted/60 px-4 py-3">
      {rows.map(
        ([label, value]) =>
          value && (
            <div key={label}>
              <dt className="text-xs text-muted-foreground">{label}</dt>
              <dd className="mt-0.5 font-medium break-words tabular-nums">{value}</dd>
            </div>
          ),
      )}
    </dl>
  )
}

