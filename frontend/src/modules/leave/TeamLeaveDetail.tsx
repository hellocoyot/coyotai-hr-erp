import { useMutation } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { useCompanySettings } from '../company/useCompanySettings'
import { CancelledByHr } from './CancelledByHr'
import { CancelForm } from './CancelForm'
import { daysText, Refused } from './leaveValues'
import { datesText, problemText, statusVariant, type TeamLeave } from './myLeaveValues'
import { useRefreshTeamLeave } from './useTeamLeave'

/** Someone's leave, opened: how it stands, its certificate, and cancelling it for them. */
export function TeamLeaveDetail({ item, close }: { item: TeamLeave; close: () => void }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const refresh = useRefreshTeamLeave()
  const [cancelling, setCancelling] = useState(false)
  const [problem, setProblem] = useState('')
  const r = item.request
  const cancel = useMutation({
    mutationFn: async (body: { from: string; to: string; reason: string }) => {
      const { error, response } = await api.POST('/api/v1/leave-requests/{id}/cancel', { params: { path: { id: r.id } }, body })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await refresh()
      toast.success(t('leave.mine.cancelled'))
      close()
    },
    onError: (error) => setProblem(problemText(t, error.message, error instanceof Refused ? error.items : [], format, true)),
  })
  const facts: [string, string][] = [
    [t('leave.hr.person'), `${item.employeeName} (${item.employeeNumber})`],
    [t('leave.mine.dates'), datesText(t, r, format)],
    [t('leave.mine.days'), daysText(t, r.days)],
    [t('leave.mine.reason'), r.reason],
    ...(r.documentNeeded || r.documentGiven ? [[t('leave.mine.document'), t(r.documentGiven ? 'leave.mine.given' : 'leave.mine.notGiven')] as [string, string]] : []),
    ...(item.limitsBroken.length > 0 ? [[t('leave.hr.wentPast'), item.limitsBroken.map((code) => t(`leave.hr.limit.${code.replace(/^leave\./, '')}`)).join(', ')] as [string, string]] : []),
  ]
  const wish = r.cancellations.find((c) => c.status === 'OPEN')
  return (
    <div className="flex flex-1 flex-col gap-5 px-5 pb-6 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant={statusVariant[r.status]}>{t(r.status === 'SENT_BACK' ? 'leave.hr.sentBack' : `leave.mine.status.${r.status}`)}</Badge>
        {r.enteredByHr && <Badge variant="outline">{t('leave.mine.byHr')}</Badge>}
      </div>
      <dl className="flex flex-col gap-3 rounded-lg border bg-muted/60 px-4 py-3">
        {facts.map(([label, value]) => (
          <div key={label}>
            <dt className="text-xs text-muted-foreground">{label}</dt>
            <dd className="mt-0.5 font-medium break-words tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
      {wish && <p className="rounded-lg bg-warning-soft px-4 py-3">{t('leave.hr.cancelWaiting', { dates: datesText(t, wish, format) })}</p>}
      <CancelledByHr request={r} />
      {item.canOpenDocument && (
        <Button asChild variant="outline">
          <a href={`/api/v1/leave-requests/${r.id}/document`} download>
            <Download aria-hidden />
            {t('leave.mine.openDocument')}
          </a>
        </Button>
      )}
      {problem && (
        <p role="alert" className="font-medium text-destructive">
          {problem}
        </p>
      )}
      {cancelling ? (
        <CancelForm request={r} about={t('leave.hr.cancelAbout')} busy={cancel.isPending} back={() => setCancelling(false)} send={(from, to, reason) => cancel.mutate({ from, to, reason })} />
      ) : (
        item.canCancelForThem && (
          <Button size="lg" variant="outline" className="mt-auto self-start" onClick={() => setCancelling(true)}>
            {t('leave.mine.cancel')}
          </Button>
        )
      )}
    </div>
  )
}
