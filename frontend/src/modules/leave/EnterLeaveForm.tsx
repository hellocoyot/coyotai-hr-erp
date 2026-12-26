import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { CheckField, TextareaField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonSearch } from '../employee/PersonSearch'
import { LeaveFields, PlanNote } from './LeaveFields'
import { Refused, refusedText } from './leaveValues'
import { askBody, blankAsk, problemText, reasonOk, type AskValues } from './myLeaveValues'
import { useEmployeeLeave, useRefreshTeamLeave } from './useTeamLeave'

/** HR enters leave for someone. It is approved at once; going past a limit of the policy needs a tick. */
export function EnterLeaveForm({ person, close }: { person?: { id: string; label: string }; close: () => void }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const refresh = useRefreshTeamLeave()
  const [chosen, setChosen] = useState(person ?? { id: '', label: '' })
  const [values, setValues] = useState<AskValues>(blankAsk)
  const [anyway, setAnyway] = useState(false)
  const [problem, setProblem] = useState('')
  const leave = useEmployeeLeave(chosen.id)
  const kinds = leave.data?.kinds.map((k) => k.kind) ?? []
  const kind = kinds.find((k) => k.typeId === values.leaveTypeId)
  const body = askBody(values, kind?.halfDays ?? false)
  const wanted = useSettled(body && kind ? JSON.stringify({ ...body, reason: '' }) : '')
  const preview = useQuery({
    queryKey: ['leave-preview', chosen.id, wanted],
    gcTime: 0,
    enabled: wanted !== '',
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.POST('/api/v1/employees/{employeeId}/leave/preview', { params: { path: { employeeId: chosen.id } }, body: JSON.parse(wanted) })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const plan = body && kind && wanted ? preview.data : undefined
  const broken = plan && !plan.problem ? plan.broken : []
  const save = useMutation({
    mutationFn: async () => {
      const { data, error } = await api.POST('/api/v1/employees/{employeeId}/leave/requests', { params: { path: { employeeId: chosen.id } }, body: { leave: body!, breakLimits: anyway } })
      if (!data) throw new Refused(error)
    },
    onSuccess: async () => {
      await refresh()
      toast.success(t('leave.hr.entered'))
      close()
    },
    onError: (error) => setProblem(problemText(t, error.message, error instanceof Refused ? error.items : [], format, true)),
  })
  const change = (next: AskValues) => {
    setProblem('')
    // The tick is for these days; other days may go past other limits.
    if (next.reason === values.reason) setAnyway(false)
    setValues(next)
  }
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = !chosen.id
      ? 'leave.hr.choosePerson'
      : !kind
        ? 'leave.hr.problem.type'
        : !body
          ? 'error.leave.dates'
          : broken.length > 0 && !anyway
            ? 'leave.hr.tickAnyway'
            : reasonOk(values.reason)
              ? ''
              : 'error.leave.reason'
    setProblem(found && t(found))
    if (!found) save.mutate()
  }
  return (
    <form noValidate className="flex flex-1 flex-col gap-5 px-5" onSubmit={submit}>
      <p className="-mt-3 text-sm text-muted-foreground">{t('leave.hr.enterAbout')}</p>
      {!person && (
        <PersonSearch
          label={t('leave.hr.person')}
          value={chosen.id}
          valueLabel={chosen.label}
          onChange={(id, label) => {
            setChosen({ id, label })
            change(blankAsk())
          }}
        />
      )}
      {leave.isError && <p role="alert">{refusedText(t, leave.error)}</p>}
      {leave.data && !leave.data.canManage && <p role="alert">{t('leave.hr.notYours')}</p>}
      {leave.data?.canManage && kinds.length === 0 && <p>{t('leave.hr.noKinds')}</p>}
      {leave.data?.canManage && kinds.length > 0 && (
        <>
          <LeaveFields kinds={kinds} values={values} change={change} />
          {plan && <PlanNote plan={plan} kind={kind} forOther />}
          {broken.length > 0 && (
            <div className="flex flex-col gap-3 rounded-lg bg-warning-soft px-4 py-3 text-sm">
              <p className="font-medium">{t('leave.hr.breaks')}</p>
              <ul className="list-disc ps-5">
                {broken.map((b) => (
                  <li key={b.code}>{problemText(t, b.code, b.items, format, true)}</li>
                ))}
              </ul>
              <CheckField label={t('leave.hr.anyway')} checked={anyway} onChange={(e) => setAnyway(e.target.checked)} />
            </div>
          )}
          <TextareaField label={t('leave.mine.reason')} maxLength={500} value={values.reason} onChange={(e) => change({ ...values, reason: e.target.value })} />
        </>
      )}
      <div className="sticky bottom-0 z-10 -mx-5 mt-auto flex flex-wrap gap-2 border-t bg-background px-5 py-4">
        {problem && (
          <p role="alert" className="basis-full text-sm font-medium text-destructive">
            {problem}
          </p>
        )}
        <Button type="submit" size="lg" className="flex-1" disabled={save.isPending || !!plan?.problem || !leave.data?.canManage}>
          {t('leave.hr.enterSave')}
        </Button>
        <Button type="button" size="lg" variant="outline" onClick={close}>
          {t('setup.cancel')}
        </Button>
      </div>
    </form>
  )
}
