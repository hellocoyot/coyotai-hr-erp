import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { TextareaField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
import { useCompanySettings } from '../company/useCompanySettings'
import { DocumentButton } from './DocumentButton'
import { LeaveFields, PlanNote } from './LeaveFields'
import { Refused } from './leaveValues'
import { askBody, blankAsk, problemText, reasonOk, type AskValues, type Kind, type LeaveView } from './myLeaveValues'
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
  const change = (next: AskValues) => {
    setProblem('')
    setValues(next)
  }
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    if (!values.leaveTypeId) return setProblem(t('error.leave.type'))
    if (!body) return setProblem(t('error.leave.dates'))
    if (!reasonOk(values.reason)) return setProblem(t('error.leave.reason'))
    send.mutate()
  }
  return (
    <form noValidate className="flex flex-1 flex-col gap-5 px-5" onSubmit={submit}>
      <LeaveFields kinds={kinds} values={values} change={change} />
      {plan && <PlanNote plan={plan} kind={kind} />}
      <TextareaField label={t('leave.mine.reason')} maxLength={500} value={values.reason} onChange={(e) => change({ ...values, reason: e.target.value })} />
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
