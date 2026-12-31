import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api, errorCode } from '../../api/client'
import { Button, Field, TextareaField } from '../../components/Form'
import { PersonSearch } from '../employee/PersonSearch'
import { useCompanySettings } from '../company/useCompanySettings'
import { Refused, refusedText } from './refusal'
import { addProblem, blankAdd, cancelProblem, type AddValues, type PunchView } from './punchValues'

/** HR adds a punch for someone: who, in or out, the day and the time on the branch's clock, and why. */
export function AddPunchForm({ day, close }: { day: string; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const [values, setValues] = useState<AddValues>(blankAdd(day))
  const [label, setLabel] = useState('')
  const [problem, setProblem] = useState('')
  const set = <K extends keyof AddValues>(key: K, value: AddValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/punches', { body: { ...values, reason: values.reason.trim() } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['punches'] })
      toast.success(t('time.punch.hr.added'))
      close()
    },
    onError: (error) => setProblem(refusedText(t, error, dateFormat)),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = addProblem(values)
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <p className="text-sm text-muted-foreground">{t('time.punch.hr.addAbout')}</p>
      <PersonSearch label={`${t('time.punch.hr.person')} *`} value={values.employeeId} valueLabel={label} onChange={(id, name) => { set('employeeId', id); setLabel(name) }} />
      <fieldset className="flex gap-4">
        <legend className="mb-1.5 text-sm font-medium">{t('time.punch.hr.kind')}</legend>
        {(['IN', 'OUT'] as const).map((kind) => (
          <label key={kind} className="flex items-center gap-2 text-sm">
            <input type="radio" name="punch-kind" checked={values.kind === kind} onChange={() => set('kind', kind)} />
            {t(`time.punch.kind.${kind}`)}
          </label>
        ))}
      </fieldset>
      <div className="grid grid-cols-2 gap-3">
        <Field label={`${t('time.punch.hr.date')} *`} type="date" value={values.date} onChange={(e) => set('date', e.target.value)} />
        <Field label={`${t('time.punch.hr.time')} *`} type="time" value={values.time} onChange={(e) => set('time', e.target.value)} />
      </div>
      <p className="-mt-3 text-sm text-muted-foreground">{t('time.punch.hr.timeHint')}</p>
      <TextareaField label={`${t('time.punch.hr.reason')} *`} maxLength={500} value={values.reason} onChange={(e) => set('reason', e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button busy={save.isPending}>{t('time.punch.hr.add')}</Button>
    </form>
  )
}

/** HR cancels a punch with a reason. The punch stays in the list, struck out. */
export function CancelPunchForm({ punch, close }: { punch: PunchView; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/punches/{id}/cancel', { params: { path: { id: punch.id } }, body: { reason: reason.trim() } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['punches'] })
      toast.success(t('time.punch.hr.cancelDone'))
      close()
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = cancelProblem(reason)
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <p className="text-sm text-muted-foreground">{t('time.punch.hr.cancelAbout', { name: punch.employeeName })}</p>
      <TextareaField label={`${t('time.punch.hr.reason')} *`} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button busy={save.isPending}>{t('time.punch.hr.cancelSave')}</Button>
    </form>
  )
}
