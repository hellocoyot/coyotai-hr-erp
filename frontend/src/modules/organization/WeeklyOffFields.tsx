import { useId } from 'react'
import { type UseFormReturn, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { components } from '../../api/schema'
import { controlClass } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import type { FormValues } from './RecordPanel'
import { DAYS, WEEKS } from './weeklyOffs'
import { cn } from 'cn'

export function WeeklyOffFields({ form, branch }: { form: UseFormReturn<FormValues>; branch?: components['schemas']['BranchView'] | null }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const id = useId()
  const values = useWatch({ control: form.control }) as FormValues
  return (
    <fieldset className="flex flex-col gap-3 rounded-lg border p-3">
      <legend className="px-1 text-sm font-semibold">{t('setup.branch.weeklyOffs')}</legend>
      {DAYS.map((day) => {
        const weeks = values[`weeks${day}`] ?? ''
        return (
          <div key={day} className="flex flex-col gap-1">
            <div className="flex items-center justify-between gap-3">
              <label htmlFor={`${id}-${day}`} className="text-sm">
                {t(`setup.day.${day}`)}
              </label>
              <select
                id={`${id}-${day}`}
                className={cn(controlClass, 'w-auto py-1.5')}
                {...form.register(`off${day}`)}
              >
                <option value="">{t('setup.branch.working')}</option>
                <option value="full">{t('setup.branch.fullOff')}</option>
                <option value="half">{t('setup.branch.halfOff')}</option>
              </select>
            </div>
            {values[`off${day}`] && (
              <div className="flex flex-wrap items-center justify-end gap-3 text-sm text-muted-foreground">
                <span>{t('setup.branch.inWeeks')}</span>
                {WEEKS.map((week) => (
                  <label key={week} className="flex items-center gap-1">
                    <input
                      type="checkbox"
                      aria-label={t('setup.branch.weekOfDay', { week, day: t(`setup.day.${day}`) })}
                      checked={weeks.includes(String(week))}
                      onChange={(event) =>
                        form.setValue(
                          `weeks${day}`,
                          WEEKS.filter((w) => (w === week ? event.target.checked : weeks.includes(String(w)))).join(''),
                        )
                      }
                    />
                    {week}
                  </label>
                ))}
              </div>
            )}
          </div>
        )
      })}
      {branch && (
        <div className="flex flex-col gap-2 border-t pt-3">
          <div className="flex flex-col gap-1">
            <label htmlFor={`${id}-from`} className="text-sm">
              {t('setup.branch.offsFrom')}
            </label>
            <input id={`${id}-from`} type="date" className={controlClass} {...form.register('weeklyOffsFrom')} />
            <p className="text-sm text-muted-foreground">{t('setup.branch.offsFromHint')}</p>
          </div>
          {branch.weeklyOffHistory.length > 1 && (
            <div>
              <h3 className="text-sm font-medium">{t('setup.branch.offsHistory')}</h3>
              <ul className="text-sm text-muted-foreground">
                {[...branch.weeklyOffHistory].reverse().map((version) => (
                  <li key={version.from}>
                    {version.from === '1970-01-01' ? t('setup.branch.offsBefore') : t('setup.branch.offsSince', { date: formatDate(version.from, dateFormat) })}
                    {': '}
                    {version.weeklyOffs.length === 0
                      ? t('setup.branch.offsNone')
                      : version.weeklyOffs.map((o) => `${t(`setup.day.${o.dayOfWeek}`)}${o.weeks.length < 5 ? ` (${o.weeks.join(', ')})` : ''}${o.halfDay ? ` ${t('setup.branch.halfOff')}` : ''}`).join(', ')}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </fieldset>
  )
}
