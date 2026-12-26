import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Field, TextareaField } from '../../components/Form'
import { reasonOk, type LeaveView } from './myLeaveValues'

/** Which days of a leave to cancel, and why. */
export function CancelForm({ request: r, about, busy, back, send }: { request: LeaveView; about: string; busy: boolean; back: () => void; send: (from: string, to: string, reason: string) => void }) {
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
        <p className="text-muted-foreground">{about}</p>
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
