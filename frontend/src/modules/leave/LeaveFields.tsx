import { useTranslation } from 'react-i18next'
import { Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { daysText } from './leaveValues'
import { problemText, withDates, type AskValues, type Kind, type Part, type Preview } from './myLeaveValues'

/** Which leave, on which days, and how much of them. The same when someone asks and when HR enters it. */
export function LeaveFields({ kinds, values, change }: { kinds: Kind[]; values: AskValues; change: (next: AskValues) => void }) {
  const { t } = useTranslation()
  const set = (patch: Partial<AskValues>) => change({ ...values, ...patch })
  const halfDays = kinds.find((k) => k.typeId === values.leaveTypeId)?.halfDays ?? false
  const single = values.from !== '' && values.from === values.to
  const several = values.from !== '' && values.to > values.from
  return (
    <>
      <SelectField label={t('leave.mine.kind')} value={values.leaveTypeId} onChange={(e) => set({ leaveTypeId: e.target.value })}>
        <option value="">{t('leave.mine.choose')}</option>
        {kinds.map((k) => (
          <option key={k.typeId} value={k.typeId}>
            {k.name}
          </option>
        ))}
      </SelectField>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('leave.mine.from')} type="date" value={values.from} onChange={(e) => change(withDates(values, { from: e.target.value }))} />
        <Field label={t('leave.mine.to')} type="date" min={values.from || undefined} value={values.to} onChange={(e) => change(withDates(values, { to: e.target.value }))} />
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
    </>
  )
}

/** What the leave takes and what is left, or why it is not possible. {@code forOther}: HR reads it about someone else. */
export function PlanNote({ plan, kind, forOther = false }: { plan: Preview; kind?: Kind; forOther?: boolean }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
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
      {!plan.problem && kind && !kind.paid && <p>{t(forOther ? 'leave.hr.unpaid' : 'leave.mine.unpaid')}</p>}
      {plan.problem && <p className="font-medium">{problemText(t, plan.problem, plan.problemItems, format, forOther)}</p>}
    </div>
  )
}
