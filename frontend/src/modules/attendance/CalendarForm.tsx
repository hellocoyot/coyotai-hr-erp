import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { type CalendarFormValues, type CalendarView, blankCalendar, calendarProblem, fromCalendar } from './holidayValues'

export type CalendarMode = { kind: 'add' } | { kind: 'edit'; calendar: CalendarView } | { kind: 'sample' }

/** Add or change a calendar, or ask for the year of the sample list. */
export function CalendarForm({ mode, close }: { mode: CalendarMode; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [values, setValues] = useState<CalendarFormValues>(() => (mode.kind === 'edit' ? fromCalendar(mode.calendar) : blankCalendar(new Date().getFullYear())))
  const [problem, setProblem] = useState('')
  const set = <K extends keyof CalendarFormValues>(key: K, value: string) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      if (mode.kind === 'sample') {
        const { error, response } = await api.POST('/api/v1/holiday-calendars/sample', { body: { year: Number(values.year) } })
        if (!response.ok) throw new Error(errorCode(error))
        return
      }
      const body = { name: values.name.trim(), year: Number(values.year), country: values.country.trim() || undefined, optionalLimit: Number(values.optionalLimit) }
      const result =
        mode.kind === 'edit'
          ? await api.PUT('/api/v1/holiday-calendars/{id}', { params: { path: { id: mode.calendar.id } }, body: { ...body, version: mode.calendar.version } })
          : await api.POST('/api/v1/holiday-calendars', { body })
      if (!result.response.ok) throw new Error(errorCode(result.error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['holiday-calendars'] })
      toast.success(t('time.holidays.saved'))
      close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = mode.kind === 'sample' ? calendarProblem({ ...values, name: 'sample' }) : calendarProblem(values)
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  const editing = mode.kind === 'edit'
  return (
    <form noValidate className="flex flex-col gap-5 px-4 pb-6" onSubmit={submit}>
      {mode.kind === 'sample' && <p className="text-sm text-muted-foreground">{t('time.holidays.sampleAbout')}</p>}
      {mode.kind !== 'sample' && <Field label={`${t('setup.name')} *`} maxLength={100} value={values.name} onChange={(e) => set('name', e.target.value)} />}
      <Field label={`${t('time.holidays.year')} *`} type="number" inputMode="numeric" disabled={editing} value={values.year} onChange={(e) => set('year', e.target.value)} />
      {editing && <p className="-mt-3 text-sm text-muted-foreground">{t('time.holidays.yearFixed')}</p>}
      {mode.kind !== 'sample' && (
        <>
          <Field label={t('time.holidays.country')} maxLength={2} value={values.country} onChange={(e) => set('country', e.target.value)} />
          <Field label={t('time.holidays.optionalLimit')} type="number" inputMode="numeric" min={0} max={30} value={values.optionalLimit} onChange={(e) => set('optionalLimit', e.target.value)} />
          <p className="-mt-3 text-sm text-muted-foreground">{t('time.holidays.optionalLimitHint')}</p>
        </>
      )}
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || t(`error.${save.error?.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={save.isPending}>{t(mode.kind === 'sample' ? 'time.holidays.makeSample' : 'setup.save')}</Button>
    </form>
  )
}
