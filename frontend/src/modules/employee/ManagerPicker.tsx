import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { PersonSearch } from './PersonSearch'

type Props = {
  /** The person being changed: cannot be their own manager. */
  employeeId: string
  value: string
  /** The name to show for {@code value} before another person is chosen (from the saved job). */
  currentLabel?: string
  onChange: (id: string) => void
}

/** Find the reporting manager; people who have left cannot be chosen. */
export function ManagerPicker({ employeeId, value, currentLabel, onChange }: Props) {
  const { t } = useTranslation()
  const [chosen, setChosen] = useState<{ id: string; label: string }>()
  return (
    <PersonSearch
      label={t('employees.job.manager')}
      value={value}
      valueLabel={chosen?.id === value ? chosen.label : currentLabel}
      emptyLabel={t('employees.job.noManager')}
      allow={(e) => e.id !== employeeId && e.status !== 'EXITED'}
      onChange={(id, label) => {
        setChosen({ id, label })
        onChange(id)
      }}
    />
  )
}
