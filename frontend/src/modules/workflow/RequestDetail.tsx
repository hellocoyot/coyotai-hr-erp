import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, Clock, Ellipsis, type LucideIcon, Minus, Send, Undo2, X } from 'lucide-react'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, TextareaField } from '../../components/Form'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from '../employee/Avatar'
import { approverText, resolveText, STATUS_STYLE } from './who'

type Action = 'approve' | 'reject' | 'send-back' | 'cancel' | 'comment' | 'resubmit'
type Step = components['schemas']['ApprovalStep']

const heading = 'mb-3 font-semibold'

const STEP_LOOK: Record<string, { icon: LucideIcon; look: string }> = {
  APPROVED: { icon: Check, look: 'bg-success-soft text-success' },
  REJECTED: { icon: X, look: 'bg-danger-soft text-danger' },
  SENT_BACK: { icon: Undo2, look: 'bg-info-soft text-info' },
  PENDING: { icon: Clock, look: 'bg-warning-soft text-warning' },
  WAITING: { icon: Ellipsis, look: 'bg-secondary text-muted-foreground' },
  SKIPPED: { icon: Minus, look: 'bg-secondary text-muted-foreground' },
}

/** One stop on the way to a decision, with a line to the next. */
function Stop({ icon: Icon, look, title, children }: { icon: LucideIcon; look: string; title: string; children: ReactNode }) {
  return (
    <li className="group flex min-w-0 gap-3 text-sm">
      <div aria-hidden className="flex shrink-0 flex-col items-center">
        <span className={`grid size-8 shrink-0 place-items-center rounded-full ${look}`}>
          <Icon className="size-4" />
        </span>
        <span className="my-1 w-px flex-1 bg-input group-last:hidden" />
      </div>
      <div className="min-w-0 pt-1 pb-4 group-last:pb-0">
        <p className="font-medium break-words">{title}</p>
        {children}
      </div>
    </li>
  )
}

/** One step: who decides, how it stands, and what they wrote. */
function StepLine({ step, sentBack, when }: { step: Step; sentBack: boolean; when: (iso: string) => string }) {
  const { t } = useTranslation()
  // The server ends the step in the same way for both, so the request itself tells a rejection from a sending back.
  const status = sentBack && step.status === 'REJECTED' ? 'SENT_BACK' : step.status
  const { icon, look } = STEP_LOOK[status] ?? STEP_LOOK.WAITING
  return (
    <Stop icon={icon} look={look} title={approverText(t, step)}>
      <p className="text-muted-foreground">
        {t(status === 'SENT_BACK' ? 'approvals.status.SENT_BACK' : `approvals.stepStatus.${status}`)}
        {step.actedByName && step.actedAt && ` · ${step.actedByName}, ${when(step.actedAt)}`}
      </p>
      {step.resolveNote && <p className="text-muted-foreground">({resolveText(t, step.resolveNote)})</p>}
      {step.escalated && (
        <Badge variant="warning" className="mt-1">
          {t('approvals.escalated')}
        </Badge>
      )}
      {step.note && <p className="mt-1 break-words">“{step.note}”</p>}
    </Stop>
  )
}

/**
 * One request: what it is, the steps, the history, and what the signed-in person may do with it. With `own` it is
 * about the reader's own request: how it stands comes first, and the reader's name is left out.
 */
export function RequestDetail({ id, own = false }: { id: string; own?: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings().data
  const [note, setNote] = useState('')
  const [title, setTitle] = useState<string | null>(null)
  const [problem, setProblem] = useState('')
  const [picked, setPicked] = useState('')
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
                ? await api.POST('/api/v1/approvals/{id}/approve', { params: { path }, body: { note, choice: picked || undefined } })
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
  const { request, steps, events, payload, choices, choice } = detail.data
  const choiceText = (code: string) => t(`approvals.choice.${request.type}.${code}`)
  const approve = () => {
    if (choices.length > 0 && !picked) return setProblem(t('error.approval.choice'))
    act.mutate('approve')
  }
  const when = (iso: string) => {
    const date = new Date(iso)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }
  const open = request.status === 'PENDING'
  // A rejected request is finished and cannot be cancelled, so a cancelled one with an ended step had been sent back.
  const sentBack = request.status === 'SENT_BACK' || request.status === 'CANCELLED'
  const busy = act.isPending
  const failure = problem && (
    <p role="alert" className="text-sm text-destructive">
      {problem}
    </p>
  )

  const stepsSection = (
    <section aria-label={t('approvals.steps')}>
      <h3 className={own ? 'sr-only' : heading}>{t('approvals.steps')}</h3>
      <ol>
        {own && (
          <Stop icon={Send} look="bg-accent text-accent-foreground" title={t('approvals.mine.youSent')}>
            <p className="text-muted-foreground">{when(request.createdAt)}</p>
          </Stop>
        )}
        {steps.map((step) => (
          <StepLine key={step.position} step={step} sentBack={sentBack} when={when} />
        ))}
      </ol>
    </section>
  )
  const historySection = (
    <section aria-label={t('approvals.history')}>
      <h3 className={heading}>{t('approvals.history')}</h3>
      <ul className="flex flex-col gap-3 text-sm">
        {events.map((event, index) => (
          <li key={index} className="flex gap-3">
            <span className="grid w-8 shrink-0 justify-items-center pt-1.5">
              <span aria-hidden className="size-2 rounded-full bg-input" />
            </span>
            <div className="min-w-0">
              <p className="break-words">
                {t(`approvals.event.${event.action}`, { name: event.actorName ?? '', note: event.note ?? '' })}
                {event.action === 'TO_ADMINS' && event.note && <span className="text-muted-foreground"> ({resolveText(t, event.note)})</span>}
              </p>
              {event.note && event.action !== 'STAND_IN' && event.action !== 'TO_ADMINS' && <p className="break-words text-muted-foreground">“{event.note}”</p>}
              <time dateTime={event.at} className="block text-xs text-muted-foreground tabular-nums">
                {when(event.at)}
              </time>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
  const cancel = detail.data.canCancel && (
    <Button variant={own ? 'outline' : 'ghost'} size={own ? 'sm' : 'default'} disabled={busy} className="self-start" onClick={() => act.mutate('cancel')}>
      {t('approvals.cancel')}
    </Button>
  )

  return (
    <div className="flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto px-5 pb-6">
      <header className="flex flex-col gap-4">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
          <h3 className="min-w-0 font-display text-xl leading-snug font-bold tracking-tight break-words">{request.title}</h3>
          <Badge variant={STATUS_STYLE[request.status]} className="mt-1">
            {t(`approvals.status.${request.status}`)}
          </Badge>
        </div>
        {own ? (
          <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
            <p className="text-muted-foreground">{request.typeLabel}</p>
            {cancel}
          </div>
        ) : (
          <div className="flex items-center gap-3 text-sm">
            <Avatar id={request.requesterId} name={request.requesterName} />
            <p className="min-w-0">
              <span className="block font-semibold break-words">{request.requesterName}</span>
              <span className="block text-muted-foreground">
                {request.typeLabel} · {when(request.createdAt)}
              </span>
            </p>
          </div>
        )}
      </header>

      {own && <div className="rounded-xl border bg-muted/60 p-4">{stepsSection}</div>}

      {/* An attendance request is changed on the day it is about, not here. */}
      {own && request.status === 'SENT_BACK' && request.type === 'attendance.correction' && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-info-soft px-4 py-3 text-sm text-info">
          <p className="min-w-0">{t('approvals.mine.changeAttendance')}</p>
          <Button asChild size="sm" variant="outline" className="text-foreground">
            <Link to="/me/attendance">{t('approvals.mine.openAttendance')}</Link>
          </Button>
        </div>
      )}

      {own && request.status === 'SENT_BACK' && request.type === 'leave.request' && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-info-soft px-4 py-3 text-sm text-info">
          <p className="min-w-0">{t('approvals.mine.changeLeave')}</p>
          <Button asChild size="sm" variant="outline" className="text-foreground">
            <Link to="/me/leave">{t('approvals.mine.openLeave')}</Link>
          </Button>
        </div>
      )}

      {choice && (
        <p className="rounded-xl border bg-muted/60 px-4 py-3.5 text-sm">
          <span className="block text-muted-foreground">{t('approvals.chosen')}</span>
          <span className="font-medium">{choiceText(choice)}</span>
        </p>
      )}

      {(request.summary || Object.keys(payload).length > 0) && (
        <div className="divide-y rounded-xl border bg-muted/60 text-sm">
          {request.summary && <p className="px-4 py-3.5 break-words whitespace-pre-wrap">{request.summary}</p>}
          {Object.keys(payload).length > 0 && (
            <dl className="grid gap-x-6 gap-y-3 px-4 py-3.5 sm:grid-cols-2">
              {Object.entries(payload).map(([key, value]) => (
                <div key={key} className="min-w-0">
                  <dt className="text-muted-foreground">{key}</dt>
                  <dd className="font-medium break-words">{value}</dd>
                </div>
              ))}
            </dl>
          )}
        </div>
      )}

      {!own && stepsSection}

      {!own && historySection}

      {!request.canDecide && failure}

      {request.canDecide && (
        <section
          // With a choice to make it is tall, and must not cover the facts the choice is about.
          className={`-mx-5 mt-auto -mb-6 flex flex-col gap-3 border-t bg-background px-5 py-4 ${choices.length > 0 ? '' : '[@media(min-height:44rem)]:sticky [@media(min-height:44rem)]:-bottom-6'}`}
          aria-label={t('approvals.yourDecision')}
        >
          {choices.length > 0 && (
            <fieldset className="flex flex-col gap-2">
              <legend className="mb-1.5 text-sm font-medium">{choiceText('title')}</legend>
              {choices.map((code) => (
                <label key={code} className="flex items-start gap-3 rounded-lg border px-4 py-3 text-sm font-medium transition-colors has-checked:border-primary has-checked:bg-accent/50">
                  <input
                    type="radio"
                    name="approval-choice"
                    className="mt-0.5"
                    checked={picked === code}
                    onChange={() => {
                      setPicked(code)
                      setProblem('')
                    }}
                  />
                  <span>
                    {choiceText(code)}
                    <span className="block font-normal text-muted-foreground">{choiceText(`${code}_HINT`)}</span>
                  </span>
                </label>
              ))}
            </fieldset>
          )}
          {failure}
          <TextareaField label={t('approvals.note')} rows={2} value={note} onChange={(e) => setNote(e.target.value)} />
          <div className="flex flex-wrap gap-2">
            <Button className="max-sm:w-full" disabled={busy} onClick={approve}>
              <Check aria-hidden />
              {t('approvals.approve')}
            </Button>
            {detail.data.canSendBack && (
              <Button className="max-sm:flex-1" variant="outline" disabled={busy} onClick={() => act.mutate('send-back')}>
                <Undo2 aria-hidden />
                {t('approvals.sendBack')}
              </Button>
            )}
            <Button className="max-sm:flex-1" variant="destructive" disabled={busy} onClick={() => act.mutate('reject')}>
              <X aria-hidden />
              {t('approvals.reject')}
            </Button>
            <Button variant="ghost" className="max-sm:w-full sm:ms-auto" disabled={busy || !note.trim()} onClick={() => act.mutate('comment')}>
              {t('approvals.addComment')}
            </Button>
          </div>
        </section>
      )}

      {detail.data.canResubmit && (
        <section className="flex flex-col gap-4 rounded-xl border bg-muted/60 p-4" aria-label={t('approvals.change')}>
          <h3 className="font-semibold">{t('approvals.change')}</h3>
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

      {own ? historySection : cancel}
    </div>
  )
}
