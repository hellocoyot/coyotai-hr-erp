import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { useCompanySettings } from '../company/useCompanySettings'
import { blankShift, crossesMidnight, fromShift, latestFullDay, shiftBody, shiftClock, shiftProblem, unreachableFullDay, type ShiftFormValues, type ShiftView } from './shiftValues'

export type ShiftMode = { kind: 'add' } | { kind: 'edit'; shift: ShiftView }

/** Add a shift or change one. Times are the branch's local clock times. */
export function ShiftForm({ mode, close }: { mode: ShiftMode; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [values, setValues] = useState<ShiftFormValues>(mode.kind === 'add' ? blankShift() : fromShift(mode.shift))
  const [problem, setProblem] = useState('')
  const set = <K extends keyof ShiftFormValues>(key: K, value: ShiftFormValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      const body = shiftBody(values, mode.kind === 'edit' ? mode.shift.version : undefined)
      const result =
        mode.kind === 'edit'
          ? await api.PUT('/api/v1/shifts/{id}', { params: { path: { id: mode.shift.id } }, body })
          : await api.POST('/api/v1/shifts', { body })
      if (!result.response.ok) throw new Error(errorCode(result.error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['shifts'] })
      toast.success(t('time.shifts.saved'))
      close()
    },
  })
  const timeFormat = useCompanySettings().data?.timeFormat ?? 'H24'
  const unreachable = unreachableFullDay(values)
  const latest = latestFullDay(values)
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = shiftProblem(values)
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <Field label={`${t('setup.name')} *`} maxLength={100} value={values.name} onChange={(e) => set('name', e.target.value)} />
      <Field label={`${t('time.shifts.code')} *`} maxLength={20} value={values.code} onChange={(e) => set('code', e.target.value)} />
      <label className="flex items-start gap-2 text-sm">
        <input type="checkbox" className="mt-0.5" checked={values.flexible} onChange={(e) => set('flexible', e.target.checked)} />
        <span>
          {t('time.shifts.flexible')}
          <span className="block text-muted-foreground">{t('time.shifts.flexibleHint')}</span>
        </span>
      </label>
      <div className="grid grid-cols-2 items-end gap-3">
        <Field label={t(values.flexible ? 'time.shifts.earliest' : 'time.shifts.start')} type="time" value={values.startTime} onChange={(e) => set('startTime', e.target.value)} />
        <Field label={t(values.flexible ? 'time.shifts.latest' : 'time.shifts.end')} type="time" value={values.endTime} onChange={(e) => set('endTime', e.target.value)} />
      </div>
      {crossesMidnight(values) && <p className="-mt-3 text-sm text-muted-foreground">{t('time.shifts.nightHint')}</p>}
      <div className="flex flex-col gap-1">
        <Field label={t('time.shifts.break')} aria-describedby="break-hint" type="number" inputMode="numeric" min={0} max={240} value={values.breakMinutes} onChange={(e) => set('breakMinutes', e.target.value)} />
        <p id="break-hint" className="text-sm text-muted-foreground">{t('time.shifts.breakHint')}</p>
      </div>
      <div className="grid grid-cols-2 items-end gap-3">
        <Field label={t('time.shifts.fullDay')} type="number" inputMode="decimal" step="0.25" min={0} value={values.fullHours} onChange={(e) => set('fullHours', e.target.value)} />
        <Field label={t('time.shifts.halfDay')} type="number" inputMode="decimal" step="0.25" min={0} value={values.halfHours} onChange={(e) => set('halfHours', e.target.value)} />
      </div>
      {!values.flexible && (
        <div className="grid grid-cols-2 items-end gap-3">
          <Field label={t('time.shifts.lateGrace')} type="number" inputMode="numeric" min={0} max={240} value={values.lateGrace} onChange={(e) => set('lateGrace', e.target.value)} />
          <Field label={t('time.shifts.earlyGrace')} type="number" inputMode="numeric" min={0} max={240} value={values.earlyGrace} onChange={(e) => set('earlyGrace', e.target.value)} />
        </div>
      )}
      {latest && (
        <p role="status" className="-mt-3 text-sm text-pretty text-muted-foreground">
          {t('time.shifts.latestFullDay', { until: shiftClock(latest.until, timeFormat), from: shiftClock(latest.from, timeFormat) })}
        </p>
      )}
      {mode.kind === 'edit' && (
        <div className="flex flex-col gap-1">
          <Field label={t('time.shifts.appliesFrom')} type="date" value={values.appliesFrom} onChange={(e) => set('appliesFrom', e.target.value)} />
          <p className="text-sm text-muted-foreground">{t('time.shifts.appliesFromHint')}</p>
        </div>
      )}
      {unreachable && (
        <p role="status" className="rounded-lg bg-warning-soft px-3.5 py-3 text-sm text-warning">
          {t('time.shifts.fullDayUnreachable', unreachable)}
        </p>
      )}
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || t(`error.${save.error?.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </form>
  )
}
