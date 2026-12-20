import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { type CalendarView, type HolidayFormValues, type HolidayView, blankHoliday, holidayProblem } from './holidayValues'

/** The holidays of one calendar: the list, and a form to add one or change the chosen one. */
export function HolidaysSheet({ calendar }: { calendar: CalendarView }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const [editing, setEditing] = useState<HolidayView | null>(null)
  const [values, setValues] = useState<HolidayFormValues>(blankHoliday(calendar.year))
  const [problem, setProblem] = useState('')
  const list = useQuery({
    queryKey: ['holiday-calendars', calendar.id, 'holidays'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/holiday-calendars/{id}/holidays', { params: { path: { id: calendar.id } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ['holiday-calendars'] })
  }
  const save = useMutation({
    mutationFn: async () => {
      const body = { date: values.date, name: values.name.trim(), optional: values.optional }
      const result = editing
        ? await api.PUT('/api/v1/holiday-calendars/{id}/holidays/{holidayId}', { params: { path: { id: calendar.id, holidayId: editing.id } }, body: { ...body, version: editing.version } })
        : await api.POST('/api/v1/holiday-calendars/{id}/holidays', { params: { path: { id: calendar.id } }, body })
      if (!result.response.ok) throw new Error(errorCode(result.error))
    },
    onSuccess: async () => {
      await refresh()
      toast.success(t('time.holidays.saved'))
      setEditing(null)
      setValues(blankHoliday(calendar.year))
    },
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.DELETE('/api/v1/holiday-calendars/{id}/holidays/{holidayId}', { params: { path: { id: calendar.id, holidayId: id } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('time.holidays.removed')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = holidayProblem(values, calendar.year)
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  return (
    <div className="flex flex-col gap-5 px-4 pb-6">
      <form noValidate className="flex flex-col gap-4 rounded-md border p-3" onSubmit={submit} aria-label={t(editing ? 'time.holidays.changeHoliday' : 'time.holidays.addHoliday')}>
        <h3 className="font-medium">{t(editing ? 'time.holidays.changeHoliday' : 'time.holidays.addHoliday')}</h3>
        <Field label={`${t('time.holidays.date')} *`} type="date" min={`${calendar.year}-01-01`} max={`${calendar.year}-12-31`} value={values.date} onChange={(e) => setValues((v) => ({ ...v, date: e.target.value }))} />
        <Field label={`${t('setup.name')} *`} maxLength={100} value={values.name} onChange={(e) => setValues((v) => ({ ...v, name: e.target.value }))} />
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-0.5 size-4" checked={values.optional} onChange={(e) => setValues((v) => ({ ...v, optional: e.target.checked }))} />
          <span>
            {t('time.holidays.optional')}
            <span className="block text-muted-foreground">{t('time.holidays.optionalHint', { count: calendar.optionalLimit })}</span>
          </span>
        </label>
        {(problem || save.isError) && (
          <p role="alert" className="text-sm text-destructive">
            {problem || t(`error.${save.error?.message}`, t('error.check'))}
          </p>
        )}
        <div className="flex flex-wrap gap-2">
          <Button busy={save.isPending}>{t(editing ? 'setup.save' : 'time.holidays.addHoliday')}</Button>
          {editing && (
            <PlainButton type="button" variant="ghost" size="lg" onClick={() => { setEditing(null); setValues(blankHoliday(calendar.year)); setProblem('') }}>
              {t('setup.cancel')}
            </PlainButton>
          )}
        </div>
      </form>
      {list.isPending && <Skeleton className="h-24 w-full" />}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && list.data.length === 0 && <p className="text-sm text-muted-foreground">{t('time.holidays.noHolidays')}</p>}
      {list.isSuccess && list.data.length > 0 && (
        <ul className="divide-y rounded-md border">
          {list.data.map((h) => (
            <li key={h.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
              <span className="flex min-w-0 flex-col">
                <span className="font-medium break-words">{h.name}</span>
                <span className="text-sm text-muted-foreground">
                  {formatDate(h.date, dateFormat)} · {t(`setup.day.${((new Date(`${h.date}T00:00:00Z`).getUTCDay() + 6) % 7) + 1}`)}
                </span>
              </span>
              <span className="flex items-center gap-2">
                {h.optional && <Badge variant="outline">{t('time.holidays.optionalBadge')}</Badge>}
                <PlainButton size="sm" variant="outline" onClick={() => { setEditing(h); setValues({ date: h.date, name: h.name, optional: h.optional }); setProblem('') }}>
                  {t('setup.edit')}
                </PlainButton>
                <PlainButton size="sm" variant="ghost" disabled={remove.isPending} onClick={() => remove.mutate(h.id)}>
                  {t('time.holidays.remove')}
                </PlainButton>
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
