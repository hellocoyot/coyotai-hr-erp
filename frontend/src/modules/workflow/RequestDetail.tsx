import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, TextareaField } from '../../components/Form'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { approverText, STATUS_STYLE } from './who'

type Action = 'approve' | 'reject' | 'send-back' | 'cancel' | 'comment' | 'resubmit'
type Step = components['schemas']['ApprovalStep']

/** One request: what it is, the steps, the history, and what the signed-in person may do with it. */
export function RequestDetail({ id }: { id: string }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings().data
  const [note, setNote] = useState('')
  const [title, setTitle] = useState<string | null>(null)
  const [problem, setProblem] = useState('')
  const detail = useQuery({
    queryKey: ['approvals', 'detail', id],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/approvals/{id}', { params: { path: { id } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const act = useMutation({
    mutationFn: async (action: Action) => {
      const path = { id }
      const result =
        action === 'cancel'
          ? await api.POST('/api/v1/approvals/{id}/cancel', { params: { path } })
          : action === 'resubmit'
            ? await api.POST('/api/v1/approvals/{id}/resubmit', {
                params: { path },
                body: { title: title ?? detail.data?.request.title ?? '', summary: note },
              })
            : action === 'comment'
              ? await api.POST('/api/v1/approvals/{id}/comment', { params: { path }, body: { note } })
              : action === 'approve'
                ? await api.POST('/api/v1/approvals/{id}/approve', { params: { path }, body: { note } })
                : action === 'reject'
                  ? await api.POST('/api/v1/approvals/{id}/reject', { params: { path }, body: { note } })
                  : await api.POST('/api/v1/approvals/{id}/send-back', { params: { path }, body: { note } })
      if (!result.response.ok) throw new Error((result.error as { code?: string } | undefined)?.code ?? 'unknown')
      return action
    },
    onSuccess: async (action) => {
      setNote('')
      setProblem('')
      toast.success(t(`approvals.done.${action}`))
      await queryClient.invalidateQueries({ queryKey: ['approvals'] })
      await queryClient.invalidateQueries({ queryKey: ['notifications'] })
    },
    onError: (error) => {
      setProblem(t(`error.${error.message}`, t('error.unknown')))
      void queryClient.invalidateQueries({ queryKey: ['approvals'] })
    },
  })

  if (detail.isPending) return <Skeleton className="m-4 h-40" />
  if (detail.isError) return <p role="alert" className="p-4">{t('error.unknown')}</p>
  const { request, steps, events, payload } = detail.data
  const when = (iso: string) => {
    const date = new Date(iso)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }
  const stepText = (step: Step) =>
    `${approverText(t, step)}${step.resolveNote ? ` (${t(`approvals.resolve.${step.resolveNote}`, step.resolveNote)})` : ''}`
  const open = request.status === 'PENDING'
  const busy = act.isPending

  return (
    <div className="flex flex-col gap-4 overflow-y-auto p-4 pt-0">
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant={STATUS_STYLE[request.status]}>{t(`approvals.status.${request.status}`)}</Badge>
        <span className="text-sm text-muted-foreground">
          {request.typeLabel} · {request.requesterName} · {when(request.createdAt)}
        </span>
      </div>
      {request.summary && <p className="text-sm whitespace-pre-wrap">{request.summary}</p>}
      {Object.keys(payload).length > 0 && (
        <dl className="grid gap-x-3 gap-y-0.5 text-sm sm:grid-cols-[max-content_1fr]">
          {Object.entries(payload).map(([key, value]) => (
            <div key={key} className="contents">
              <dt className="text-muted-foreground">{key}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      )}

      <section aria-label={t('approvals.steps')}>
        <h3 className="mb-1 text-sm font-semibold">{t('approvals.steps')}</h3>
        <ol className="flex flex-col gap-1.5">
          {steps.map((step) => (
            <li key={step.position} className="flex flex-wrap items-center gap-2 rounded-md border bg-background p-2 text-sm">
              <Badge variant={step.status === 'APPROVED' ? 'default' : step.status === 'REJECTED' ? 'destructive' : 'outline'}>
                {t(`approvals.stepStatus.${step.status}`)}
              </Badge>
              <span>{stepText(step)}</span>
              {step.escalated && <Badge variant="secondary">{t('approvals.escalated')}</Badge>}
              {step.actedByName && step.actedAt && (
                <span className="text-xs text-muted-foreground">
                  {step.actedByName}, {when(step.actedAt)}
                </span>
              )}
              {step.note && <span className="w-full text-xs text-muted-foreground">“{step.note}”</span>}
            </li>
          ))}
        </ol>
      </section>

      <section aria-label={t('approvals.history')}>
        <h3 className="mb-1 text-sm font-semibold">{t('approvals.history')}</h3>
        <ul className="flex flex-col gap-1 text-sm">
          {events.map((event, index) => (
            <li key={index}>
              <span className="text-xs text-muted-foreground">{when(event.at)} · </span>
              {t(`approvals.event.${event.action}`, { name: event.actorName ?? '', note: event.note ?? '' })}
              {event.note && event.action !== 'STAND_IN' && event.action !== 'TO_ADMINS' && (
                <span className="text-muted-foreground"> — “{event.note}”</span>
              )}
              {event.action === 'TO_ADMINS' && event.note && (
                <span className="text-muted-foreground"> ({t(`approvals.resolve.${event.note}`, event.note)})</span>
              )}
            </li>
          ))}
        </ul>
      </section>

      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}

      {request.canDecide && (
        <section className="flex flex-col gap-2 rounded-md border bg-background p-3" aria-label={t('approvals.yourDecision')}>
          <TextareaField label={t('approvals.note')} value={note} onChange={(e) => setNote(e.target.value)} />
          <div className="flex flex-wrap gap-2">
            <Button disabled={busy} onClick={() => act.mutate('approve')}>
              {t('approvals.approve')}
            </Button>
            <Button variant="outline" disabled={busy} onClick={() => act.mutate('send-back')}>
              {t('approvals.sendBack')}
            </Button>
            <Button variant="destructive" disabled={busy} onClick={() => act.mutate('reject')}>
              {t('approvals.reject')}
            </Button>
            <Button variant="ghost" disabled={busy || !note.trim()} onClick={() => act.mutate('comment')}>
              {t('approvals.addComment')}
            </Button>
          </div>
          <p className="text-xs text-muted-foreground">{t('approvals.noteRule')}</p>
        </section>
      )}

      {detail.data.canResubmit && (
        <section className="flex flex-col gap-2 rounded-md border bg-background p-3" aria-label={t('approvals.change')}>
          <h3 className="text-sm font-semibold">{t('approvals.change')}</h3>
          <Field label={t('approvals.titleField')} value={title ?? request.title} onChange={(e) => setTitle(e.target.value)} />
          <TextareaField label={t('approvals.details')} value={note || (request.summary ?? '')} onChange={(e) => setNote(e.target.value)} />
          <Button disabled={busy} className="self-start" onClick={() => act.mutate('resubmit')}>
            {t('approvals.sendAgain')}
          </Button>
        </section>
      )}

      {(open || request.status === 'SENT_BACK') && !request.canDecide && !detail.data.canResubmit && (
        <section className="flex flex-col gap-2" aria-label={t('approvals.commentLabel')}>
          <TextareaField label={t('approvals.commentLabel')} value={note} onChange={(e) => setNote(e.target.value)} />
          <Button variant="outline" disabled={busy || !note.trim()} className="self-start" onClick={() => act.mutate('comment')}>
            {t('approvals.addComment')}
          </Button>
        </section>
      )}

      {detail.data.canCancel && (
        <Button variant="ghost" disabled={busy} className="self-start" onClick={() => act.mutate('cancel')}>
          {t('approvals.cancel')}
        </Button>
      )}
    </div>
  )
}
