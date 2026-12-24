import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { useJobChoices } from '../employee/useJobChoices'
import type { CalendarView } from './holidayValues'

/** Which branches follow this calendar in its year. A branch on another calendar that year moves here. */
export function CalendarBranches({ calendar, others, close }: { calendar: CalendarView; others: CalendarView[]; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const [chosen, setChosen] = useState<string[]>(calendar.branchIds)
  const [countsFrom, setCountsFrom] = useState('')
  const elsewhere = new Map<string, string>()
  for (const c of others) if (c.id !== calendar.id && c.year === calendar.year) for (const b of c.branchIds) elsewhere.set(b, c.name)
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/holiday-calendars/{id}/branches', { params: { path: { id: calendar.id } }, body: { branchIds: chosen, validFrom: countsFrom || undefined } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['holiday-calendars'] })
      toast.success(t('time.holidays.saved'))
      close()
    },
  })
  const branches = (choices.data?.branches ?? []).filter((b) => b.active || chosen.includes(b.id))
  return (
    <div className="flex flex-col gap-4 px-4 pb-6">
      <p className="text-sm text-muted-foreground">{t('time.holidays.branchesAbout', { year: calendar.year })}</p>
      {branches.length === 0 && <p className="text-sm">{t('time.holidays.noBranches')}</p>}
      <ul className="flex flex-col gap-3">
        {branches.map((b) => (
          <li key={b.id}>
            <label className="flex items-start gap-2 text-sm">
              <input
                type="checkbox"
                className="mt-0.5 size-4"
                checked={chosen.includes(b.id)}
                onChange={(e) => setChosen(e.target.checked ? [...chosen, b.id] : chosen.filter((id) => id !== b.id))}
              />
              <span>
                {b.name}
                {elsewhere.has(b.id) && !chosen.includes(b.id) && (
                  <span className="block text-muted-foreground">{t('time.holidays.usesOther', { name: elsewhere.get(b.id) })}</span>
                )}
                {elsewhere.has(b.id) && chosen.includes(b.id) && (
                  <span className="block text-muted-foreground">{t('time.holidays.willMove', { name: elsewhere.get(b.id) })}</span>
                )}
              </span>
            </label>
          </li>
        ))}
      </ul>
      <Field label={t('time.countsFrom')} type="date" value={countsFrom} onChange={(e) => setCountsFrom(e.target.value)} />
      <p className="-mt-2 text-sm text-muted-foreground">{t('time.countsFromHint')}</p>
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${save.error.message}`, t('error.check'))}
        </p>
      )}
      <form
        onSubmit={(event) => {
          event.preventDefault()
          save.mutate()
        }}
      >
        <Button busy={save.isPending}>{t('setup.save')}</Button>
      </form>
    </div>
  )
}
