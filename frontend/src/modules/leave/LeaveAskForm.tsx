import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { Field, SelectField, TextareaField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { DocumentButton } from './DocumentButton'
import { daysText, Refused } from './leaveValues'
import { askBody, blankAsk, problemText, reasonOk, withDates, type AskValues, type Kind, type LeaveView, type Part } from './myLeaveValues'
import { saveDocument } from './saveDocument'
import { useRefreshLeave } from './useMyLeave'

/** Ask for leave, or change a request that was sent back. What it takes is worked out while the dates are chosen. */
export function LeaveAskForm({ kinds, request, close }: { kinds: Kind[]; request?: LeaveView; close: () => void }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const refresh = useRefreshLeave()
  const [values, setValues] = useState<AskValues>(() =>
    request
      ? { leaveTypeId: request.leaveTypeId, from: request.from, to: request.to, fromPart: request.fromPart, toPart: request.toPart, reason: request.reason }
      : blankAsk(),
  )
  const [file, setFile] = useState<File | null>(null)
  const [problem, setProblem] = useState('')
  const kind = kinds.find((k) => k.typeId === values.leaveTypeId)
  const halfDays = kind?.halfDays ?? false
  const body = askBody(values, halfDays)
  // The reason changes nothing, so the server is not asked again for every letter of it.
  const wanted = useSettled(body ? JSON.stringify({ ...body, reason: '' }) : '')
  const preview = useQuery({
    // Not under "me": sending the request refreshes that, and this would then complain about the leave just asked for.
    queryKey: ['leave-preview', wanted, request?.id],
    gcTime: 0,
    enabled: wanted !== '',
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.POST('/api/v1/me/leave/preview', { params: { query: { changing: request?.id } }, body: JSON.parse(wanted) })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const plan = body && wanted ? preview.data : undefined
  const send = useMutation({
    mutationFn: async () => {
      if (request) {
        const { error, response } = await api.PUT('/api/v1/me/leave/requests/{id}', { params: { path: { id: request.id } }, body: body! })
        if (!response.ok) throw new Refused(error)
      }
      let id = request?.id
      if (!id) {
        const { data, error } = await api.POST('/api/v1/me/leave/requests', { body: body! })
        if (!data) throw new Refused(error)
        id = data.id
      }
      if (!file) return 'leave.mine.sent'
      // The request is already sent, so a failed upload must not look like a failed request.
      return saveDocument(id, file).then(() => 'leave.mine.sent', () => 'leave.mine.sentWithoutFile')
    },
    onSuccess: async (message) => {
      await refresh()
      if (message === 'leave.mine.sent') toast.success(t(message))
      else toast.error(t(message))
      close()
    },
    onError: (error) => setProblem(problemText(t, error.message, error instanceof Refused ? error.items : [], format)),
  })
  const set = (patch: Partial<AskValues>) => {
    setProblem('')
    setValues((v) => ({ ...v, ...patch }))
  }
  const dates = (patch: { from?: string; to?: string }) => {
    setProblem('')
    setValues((v) => withDates(v, patch))
  }
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    if (!values.leaveTypeId) return setProblem(t('error.leave.type'))
    if (!body) return setProblem(t('error.leave.dates'))
    if (!reasonOk(values.reason)) return setProblem(t('error.leave.reason'))
    send.mutate()
  }
  const single = values.from !== '' && values.from === values.to
  const several = values.from !== '' && values.to > values.from
  return (
    <form noValidate className="flex flex-1 flex-col gap-5 px-5" onSubmit={submit}>
      <SelectField label={t('leave.mine.kind')} value={values.leaveTypeId} onChange={(e) => set({ leaveTypeId: e.target.value })}>
        <option value="">{t('leave.mine.choose')}</option>
        {kinds.map((k) => (
          <option key={k.typeId} value={k.typeId}>
            {k.name}
          </option>
        ))}
      </SelectField>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('leave.mine.from')} type="date" value={values.from} onChange={(e) => dates({ from: e.target.value })} />
        <Field label={t('leave.mine.to')} type="date" min={values.from || undefined} value={values.to} onChange={(e) => dates({ to: e.target.value })} />
      </div>
      {halfDays && single && (
        <SelectField label={t('leave.mine.howMuch')} value={values.fromPart} onChange={(e) => set({ fromPart: e.target.value as Part, toPart: e.target.value as Part })}>
          {(['FULL', 'FIRST', 'SECOND'] as const).map((part) => (
            <option key={part} value={part}>
              {t(`leave.mine.part.${part}`)}
            </option>
          ))}
        </SelectField>
      )}
      {halfDays && several && (
        <div className="grid grid-cols-2 gap-3">
          <SelectField label={t('leave.mine.startsAt')} value={values.fromPart} onChange={(e) => set({ fromPart: e.target.value as Part })}>
            <option value="FULL">{t('leave.mine.part.FULL')}</option>
            <option value="SECOND">{t('leave.mine.fromMiddle')}</option>
          </SelectField>
          <SelectField label={t('leave.mine.endsAt')} value={values.toPart} onChange={(e) => set({ toPart: e.target.value as Part })}>
            <option value="FULL">{t('leave.mine.part.FULL')}</option>
            <option value="FIRST">{t('leave.mine.untilMiddle')}</option>
          </SelectField>
        </div>
      )}
      {plan && (
        <div aria-live="polite" className={`flex flex-col gap-1 rounded-lg px-4 py-3 text-sm ${plan.problem ? 'bg-warning-soft' : 'bg-muted'}`}>
          {plan.days > 0 && (
            <p className="font-medium">
              {t('leave.mine.takes', { days: daysText(t, plan.days) })} {plan.dates.some((d) => d.between) && t('leave.mine.takesOff')}
            </p>
          )}
          {!plan.problem &&
            plan.years.map((y) => (
              <p key={y.yearStart}>
                {t(plan.years.length > 1 ? 'leave.mine.leavesYear' : 'leave.mine.leaves', { days: daysText(t, y.after), date: formatDate(y.yearStart, format) })}
              </p>
            ))}
          {!plan.problem && kind && !kind.paid && <p>{t('leave.mine.unpaid')}</p>}
          {plan.problem && <p className="font-medium">{problemText(t, plan.problem, plan.problemItems, format)}</p>}
        </div>
      )}
      <TextareaField label={t('leave.mine.reason')} maxLength={500} value={values.reason} onChange={(e) => set({ reason: e.target.value })} />
      {plan?.documentNeeded && !request?.documentGiven && (
        <div className="flex flex-col gap-2 text-sm">
          <p>{t('leave.mine.documentNeeded')}</p>
          <DocumentButton label={file?.name ?? t('leave.mine.addDocument')} choose={setFile} />
        </div>
      )}
      <div className="sticky bottom-0 z-10 -mx-5 mt-auto flex flex-wrap gap-2 border-t bg-background px-5 py-4">
        {problem && (
          <p role="alert" className="basis-full text-sm font-medium text-destructive">
            {problem}
          </p>
        )}
        <Button type="submit" size="lg" className="flex-1" disabled={send.isPending || !!plan?.problem}>
          {t(request ? 'leave.mine.sendAgain' : 'leave.mine.send')}
        </Button>
        <Button type="button" size="lg" variant="outline" onClick={close}>
          {t('setup.cancel')}
        </Button>
      </div>
    </form>
  )
}
