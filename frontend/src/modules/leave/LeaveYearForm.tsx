import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { type LeaveSettings, Refused, refusedText } from './leaveValues'

const MONTHS = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]
const RULES = ['BY_15TH', 'FULL_MONTH', 'EXACT_DAYS'] as const

/** The leave year and the new joiner rule of one legal company. Two forms, as each counts from its own date. */
export function LeaveYearForm({ settings }: { settings: LeaveSettings }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [month, setMonth] = useState(settings.startMonth)
  const [yearFrom, setYearFrom] = useState('')
  const [rule, setRule] = useState(settings.joinerRule)
  const [ruleFrom, setRuleFrom] = useState('')
  const params = { path: { legalEntityId: settings.legalEntityId } }
  const done = async () => {
    await queryClient.invalidateQueries({ queryKey: ['leave'] })
    toast.success(t('setup.saved'))
  }
  const saveYear = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/leave-settings/{legalEntityId}/year', { params, body: { startMonth: month, validFrom: yearFrom || undefined } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: done,
  })
  const saveRule = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/leave-settings/{legalEntityId}/new-joiners', { params, body: { rule, validFrom: ruleFrom || undefined } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: done,
  })
  return (
    <div className="flex flex-col gap-8 px-4 pb-6">
      <form
        noValidate
        aria-label={t('leave.year.title')}
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault()
          saveYear.mutate()
        }}
      >
        <SelectField label={t('leave.year.starts')} value={month} onChange={(e) => setMonth(Number(e.target.value))}>
          {MONTHS.map((m) => (
            <option key={m} value={m}>
              {t(`setup.month.${m}`)}
            </option>
          ))}
        </SelectField>
        {!settings.noPolicies && (
          <div className="flex flex-col gap-1">
            <Field label={t('time.countsFrom')} type="date" value={yearFrom} onChange={(e) => setYearFrom(e.target.value)} />
            <p className="text-sm text-muted-foreground">{t('leave.year.fromHint')}</p>
          </div>
        )}
        {saveYear.isError && (
          <p role="alert" className="text-sm text-destructive">
            {refusedText(t, saveYear.error)}
          </p>
        )}
        <Button busy={saveYear.isPending}>{t('leave.year.save')}</Button>
      </form>
      <form
        noValidate
        aria-label={t('leave.joiner.title')}
        className="flex flex-col gap-4 border-t pt-6"
        onSubmit={(event) => {
          event.preventDefault()
          saveRule.mutate()
        }}
      >
        <fieldset className="flex flex-col gap-3">
          <legend className="mb-2 text-sm font-medium">{t('leave.joiner.title')}</legend>
          {RULES.map((r) => (
            <label key={r} className="flex items-start gap-2 text-sm">
              <input type="radio" name="joiner" className="mt-0.5 size-4 shrink-0" checked={rule === r} onChange={() => setRule(r)} />
              <span>
                {t(`leave.joiner.${r}`)}
                <span className="block text-muted-foreground">{t(`leave.joiner.hint.${r}`)}</span>
              </span>
            </label>
          ))}
        </fieldset>
        {!settings.noPolicies && (
          <div className="flex flex-col gap-1">
            <Field label={t('leave.joiner.from')} type="date" value={ruleFrom} onChange={(e) => setRuleFrom(e.target.value)} />
            <p className="text-sm text-muted-foreground">{t('leave.joiner.fromHint')}</p>
          </div>
        )}
        {saveRule.isError && (
          <p role="alert" className="text-sm text-destructive">
            {refusedText(t, saveRule.error)}
          </p>
        )}
        <Button busy={saveRule.isPending}>{t('leave.joiner.save')}</Button>
      </form>
    </div>
  )
}
