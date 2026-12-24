import { useMutation, useQueryClient } from '@tanstack/react-query'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { blankRule, fromRule, isPeriodic, type LeavePolicy, type LeaveRule, type LeaveType, Refused, refusedText, ruleBody, ruleProblem, type RuleValues } from './leaveValues'

type Props = { policy: LeavePolicy; type: LeaveType; rule?: LeaveRule; close: () => void }

function Part({ title, children }: { title: string; children: ReactNode }) {
  return (
    <fieldset className="flex flex-col gap-4 rounded-md border p-4">
      <legend className="px-1 text-sm font-semibold">{title}</legend>
      {children}
    </fieldset>
  )
}

function Tick({ label, hint, checked, onChange }: { label: string; hint?: string; checked: boolean; onChange: (on: boolean) => void }) {
  return (
    <label className="flex items-start gap-2 text-sm">
      <input type="checkbox" className="mt-0.5 size-4 shrink-0" checked={checked} onChange={(e) => onChange(e.target.checked)} />
      <span>
        {label}
        {hint && <span className="block text-muted-foreground">{hint}</span>}
      </span>
    </label>
  )
}

/** The rules of one kind of leave in a policy, in four parts. Used to add it and to change it. */
export function LeaveRuleForm({ policy, type, rule, close }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [values, setValues] = useState<RuleValues>(rule ? fromRule(rule) : blankRule(type.kind))
  const [validFrom, setValidFrom] = useState('')
  const [problem, setProblem] = useState('')
  const set = <K extends keyof RuleValues>(key: K, value: RuleValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/leave-policies/{id}/rules/{leaveTypeId}', {
        params: { path: { id: policy.id, leaveTypeId: type.id } },
        body: { included: true, rule: ruleBody(values), validFrom: validFrom || undefined, version: policy.version },
      })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['leave'] })
      toast.success(t('setup.saved'))
      close()
    },
  })
  const number = (key: 'days' | 'usableMonths' | 'minDays' | 'maxDays' | 'noticeDays' | 'lateDays' | 'documentAfterDays' | 'belowZeroDays' | 'carryDays' | 'carryMonths' | 'encashLimit' | 'compOffValidDays') => (
    <Field label={t(`leave.rule.${key}`)} type="text" inputMode="decimal" value={values[key]} onChange={(e) => set(key, e.target.value)} />
  )
  const compOff = type.kind === 'COMP_OFF'
  const periodic = isPeriodic(values.credit)
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-4 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        const found = ruleProblem(values)
        setProblem(found ? t(found) : '')
        if (!found) save.mutate()
      }}
    >
      <Part title={t('leave.rule.partDays')}>
        {compOff ? (
          <>
            <p className="text-sm text-muted-foreground">{t('leave.rule.workedAbout')}</p>
            {number('compOffValidDays')}
          </>
        ) : (
          <>
            <SelectField label={t('leave.rule.credit')} value={values.credit} onChange={(e) => set('credit', e.target.value as RuleValues['credit'])}>
              {(['MONTHLY', 'QUARTERLY', 'YEARLY', 'PER_CASE'] as const).map((c) => (
                <option key={c} value={c}>
                  {t(`leave.choice.${c}`)}
                </option>
              ))}
            </SelectField>
            <Field label={t(periodic ? 'leave.rule.days' : 'leave.rule.daysCase')} type="text" inputMode="decimal" value={values.days} onChange={(e) => set('days', e.target.value)} />
          </>
        )}
      </Part>
      <Part title={t('leave.rule.partWho')}>
        <SelectField label={t('leave.rule.usable')} value={values.usable} onChange={(e) => set('usable', e.target.value as RuleValues['usable'])}>
          {(['FIRST_DAY', 'AFTER_MONTHS', 'AFTER_CONFIRMATION'] as const).map((u) => (
            <option key={u} value={u}>
              {t(`leave.choice.${u}`)}
            </option>
          ))}
        </SelectField>
        {values.usable === 'AFTER_MONTHS' && number('usableMonths')}
        {values.usable !== 'FIRST_DAY' && <p className="text-sm text-muted-foreground">{t('leave.rule.usableHint')}</p>}
        <SelectField label={t('leave.rule.gender')} value={values.gender} onChange={(e) => set('gender', e.target.value as RuleValues['gender'])}>
          <option value="">{t('leave.choice.EVERYONE')}</option>
          <option value="FEMALE">{t('leave.choice.FEMALE')}</option>
          <option value="MALE">{t('leave.choice.MALE')}</option>
        </SelectField>
      </Part>
      <Part title={t('leave.rule.partAsking')}>
        <Tick label={t('leave.rule.halfDays')} checked={values.halfDays} onChange={(on) => setValues((v) => ({ ...v, halfDays: on, minDays: !on && v.minDays === '0.5' ? '1' : v.minDays }))} />
        <div className="grid grid-cols-2 items-end gap-3">
          {number('minDays')}
          {number('maxDays')}
        </div>
        <p className="-mt-2 text-sm text-muted-foreground">{t('leave.rule.maxHint')}</p>
        <SelectField label={t('leave.rule.asking')} value={values.asking} onChange={(e) => set('asking', e.target.value as RuleValues['asking'])}>
          {(['ANY', 'BEFORE', 'AFTER'] as const).map((a) => (
            <option key={a} value={a}>
              {t(`leave.choice.${a}`)}
            </option>
          ))}
        </SelectField>
        {values.asking === 'BEFORE' && number('noticeDays')}
        {values.asking === 'AFTER' && number('lateDays')}
        <Tick label={t('leave.rule.offsCount')} hint={t('leave.rule.offsCountHint')} checked={values.offsCount} onChange={(on) => set('offsCount', on)} />
        <div className="flex flex-col gap-1">
          {number('documentAfterDays')}
          <p className="text-sm text-muted-foreground">{t('leave.rule.documentHint')}</p>
        </div>
        {periodic && (
          <div className="flex flex-col gap-1">
            {number('belowZeroDays')}
            <p className="text-sm text-muted-foreground">{t('leave.rule.belowZeroHint')}</p>
          </div>
        )}
      </Part>
      {periodic && (
        <Part title={t('leave.rule.partYearEnd')}>
          <div className="flex flex-col gap-1">
            {number('carryDays')}
            <p className="text-sm text-muted-foreground">{t('leave.rule.carryHint')}</p>
          </div>
          {Number(values.carryDays.replace(',', '.')) > 0 && (
            <div className="flex flex-col gap-1">
              {number('carryMonths')}
              <p className="text-sm text-muted-foreground">{t('leave.rule.carryMonthsHint')}</p>
            </div>
          )}
          <Tick label={t('leave.rule.encashRest')} hint={t('leave.rule.encashRestHint')} checked={values.encashRest} onChange={(on) => set('encashRest', on)} />
          {values.encashRest && number('encashLimit')}
          <Tick label={t('leave.rule.encashOnExit')} checked={values.encashOnExit} onChange={(on) => set('encashOnExit', on)} />
        </Part>
      )}
      <div className="flex flex-col gap-1">
        <Field label={t('time.countsFrom')} type="date" value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
        <p className="text-sm text-muted-foreground">{t('leave.rule.fromHint')}</p>
      </div>
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || refusedText(t, save.error!)}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </form>
  )
}

/** Takes one kind of leave out of a policy, from a day. */
export function LeaveRuleRemove({ policy, type, close }: Omit<Props, 'rule'>) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [validFrom, setValidFrom] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/leave-policies/{id}/rules/{leaveTypeId}', {
        params: { path: { id: policy.id, leaveTypeId: type.id } },
        body: { included: false, validFrom: validFrom || undefined, version: policy.version },
      })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['leave'] })
      toast.success(t('setup.saved'))
      close()
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-4 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <p className="text-sm">{t('leave.policy.takeOutAbout', { type: type.name })}</p>
      <div className="flex flex-col gap-1">
        <Field label={t('time.countsFrom')} type="date" value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
        <p className="text-sm text-muted-foreground">{t('leave.rule.fromHint')}</p>
      </div>
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {refusedText(t, save.error)}
        </p>
      )}
      <Button busy={save.isPending}>{t('leave.policy.takeOut')}</Button>
    </form>
  )
}
