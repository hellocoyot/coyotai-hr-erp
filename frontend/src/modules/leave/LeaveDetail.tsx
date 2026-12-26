import { useMutation } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { Field, TextareaField } from '../../components/Form'
import { useCompanySettings } from '../company/useCompanySettings'
import { DocumentButton } from './DocumentButton'
import { daysText, Refused } from './leaveValues'
import { datesText, problemText, reasonOk, statusVariant, type LeaveView } from './myLeaveValues'
import { saveDocument } from './saveDocument'
import { useRefreshLeave } from './useMyLeave'

/** One of my requests, opened: how it stands, its document, and what I can still do with it. */
export function LeaveDetail({ request: r, change }: { request: LeaveView; change: () => void }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const refresh = useRefreshLeave()
  const [cancelling, setCancelling] = useState(false)
  const [problem, setProblem] = useState('')
  const act = useMutation({
    mutationFn: async (work: () => Promise<string>) => work(),
    onSuccess: async (message) => {
      setProblem('')
      await refresh()
      toast.success(t(message))
      setCancelling(false)
    },
    onError: (error) => setProblem(problemText(t, error.message, error instanceof Refused ? error.items : [], format)),
  })
  const path = { params: { path: { id: r.id } } }
  const withdraw = async () => {
    const { error, response } = await api.POST('/api/v1/me/leave/requests/{id}/withdraw', path)
    if (!response.ok) throw new Refused(error)
    return 'leave.mine.withdrawn'
  }
  const keep = async () => {
    const { error, response } = await api.POST('/api/v1/me/leave/requests/{id}/cancellation/withdraw', path)
    if (!response.ok) throw new Refused(error)
    return 'leave.mine.kept'
  }
  const cancel = async (from: string, to: string, reason: string) => {
    const { data, error } = await api.POST('/api/v1/me/leave/requests/{id}/cancel', { ...path, body: { from, to, reason } })
    if (!data) throw new Refused(error)
    return data.done ? 'leave.mine.cancelled' : 'leave.mine.cancelAsked'
  }
  const open = r.status === 'WAITING' || r.status === 'SENT_BACK'
  const last = r.cancellations.at(-1)
  const facts: [string, string][] = [
    [t('leave.mine.dates'), datesText(t, r, format)],
    [t('leave.mine.days'), daysText(t, r.days)],
    [t('leave.mine.reason'), r.reason],
  ]
  const approval = last?.status === 'OPEN' ? last.approvalRequestId : r.approvalRequestId
  return (
    <div className="flex flex-1 flex-col gap-5 px-5 pb-6 text-sm">
      <div>
        <Badge variant={statusVariant[r.status]}>{t(`leave.mine.status.${r.status}`)}</Badge>
      </div>
      <dl className="flex flex-col gap-3 rounded-lg border bg-muted/60 px-4 py-3">
        {facts.map(([label, value]) => (
          <div key={label}>
            <dt className="text-xs text-muted-foreground">{label}</dt>
            <dd className="mt-0.5 font-medium break-words tabular-nums">{value}</dd>
          </div>
        ))}
        {(r.documentNeeded || r.documentGiven) && (
          <div>
            <dt className="text-xs text-muted-foreground">{t('leave.mine.document')}</dt>
            <dd className={`mt-0.5 font-medium ${r.documentGiven ? '' : 'text-warning'}`}>{t(r.documentGiven ? 'leave.mine.given' : 'leave.mine.notGiven')}</dd>
          </div>
        )}
      </dl>
      {last?.status === 'OPEN' && (
        <div className="flex flex-col items-start gap-2 rounded-lg bg-warning-soft px-4 py-3">
          <p>{t('leave.mine.cancelWaiting', { dates: datesText(t, last, format) })}</p>
          <Button size="sm" variant="outline" disabled={act.isPending} onClick={() => act.mutate(keep)}>
            {t('leave.mine.keepLeave')}
          </Button>
        </div>
      )}
      {last?.status === 'REJECTED' && r.status === 'APPROVED' && <p className="rounded-lg bg-muted px-4 py-3">{t('leave.mine.cancelRejected', { dates: datesText(t, last, format) })}</p>}
      {r.documentGiven && (
        <Button asChild variant="outline">
          <a href={`/api/v1/me/leave/requests/${r.id}/document`} download>
            <Download aria-hidden />
            {t('leave.mine.openDocument')}
          </a>
        </Button>
      )}
      {r.canGiveDocument && (
        <DocumentButton
          label={t(r.documentGiven ? 'leave.mine.replaceDocument' : 'leave.mine.addDocument')}
          disabled={act.isPending}
          choose={(file) => act.mutate(() => saveDocument(r.id, file).then(() => 'leave.mine.documentSaved'))}
        />
      )}
      {approval && (
        <Link to={`/me/requests/${approval}`} className="font-medium text-accent-foreground underline-offset-4 hover:underline">
          {t('leave.mine.progress')}
        </Link>
      )}
      {problem && (
        <p role="alert" className="font-medium text-destructive">
          {problem}
        </p>
      )}
      {cancelling ? (
        <CancelForm request={r} busy={act.isPending} back={() => setCancelling(false)} send={(from, to, reason) => act.mutate(() => cancel(from, to, reason))} />
      ) : (
        <div className="mt-auto flex flex-wrap gap-2">
          {r.status === 'SENT_BACK' && (
            <Button size="lg" className="flex-1" onClick={change}>
              {t('leave.mine.change')}
            </Button>
          )}
          {open && (
            <Button size="lg" variant="outline" disabled={act.isPending} onClick={() => act.mutate(withdraw)}>
              {t('leave.mine.withdraw')}
            </Button>
          )}
          {r.canCancel && (
            <Button size="lg" variant="outline" onClick={() => setCancelling(true)}>
              {t('leave.mine.cancel')}
            </Button>
          )}
        </div>
      )}
    </div>
  )
}

function CancelForm({ request: r, busy, back, send }: { request: LeaveView; busy: boolean; back: () => void; send: (from: string, to: string, reason: string) => void }) {
  const { t } = useTranslation()
  // As it was when the form opened: once the days are cancelled there are none left, a moment before the form closes.
  const [live] = useState(() => r.dates.filter((d) => !d.cancelled && !d.between && d.days > 0))
  const [from, setFrom] = useState(live[0].date)
  const [to, setTo] = useState(live[live.length - 1].date)
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState('')
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = !from || !to || to < from ? 'error.leave.dates' : reasonOk(reason) ? '' : 'error.leave.reason'
    setProblem(found && t(found))
    if (!found) send(from, to, reason.trim())
  }
  return (
    <form noValidate className="flex flex-col gap-4 rounded-xl border p-4" onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t('leave.mine.cancelTitle')}</h3>
        <p className="text-muted-foreground">{t(r.cancelsAtOnce ? 'leave.mine.cancelNow' : 'leave.mine.cancelAsk')}</p>
      </div>
      {live.length > 1 && (
        <div className="grid grid-cols-2 gap-3">
          <Field label={t('leave.mine.from')} type="date" min={live[0].date} max={live[live.length - 1].date} value={from} onChange={(e) => setFrom(e.target.value)} />
          <Field label={t('leave.mine.to')} type="date" min={from} max={live[live.length - 1].date} value={to} onChange={(e) => setTo(e.target.value)} />
        </div>
      )}
      <TextareaField label={t('leave.mine.cancelReason')} rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      {problem && (
        <p role="alert" className="text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={busy}>
          {t('leave.mine.cancelSend')}
        </Button>
        <Button type="button" variant="outline" onClick={back}>
          {t('leave.mine.back')}
        </Button>
      </div>
    </form>
  )
}
