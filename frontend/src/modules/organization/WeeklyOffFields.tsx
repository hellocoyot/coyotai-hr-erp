import { useId } from 'react'
import { type UseFormReturn, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { controlClass } from '../../components/Form'
import type { FormValues } from './RecordPanel'
import { DAYS, WEEKS } from './weeklyOffs'

export function WeeklyOffFields({ form }: { form: UseFormReturn<FormValues> }) {
  const { t } = useTranslation()
  const id = useId()
  const values = useWatch({ control: form.control }) as FormValues
  return (
    <fieldset className="flex flex-col gap-3 rounded-md border p-3">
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
                className={`${controlClass} w-auto py-1.5`}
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
    </fieldset>
  )
}
