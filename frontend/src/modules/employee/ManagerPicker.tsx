import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import { Field, SelectField } from '../../components/Form'

type Props = {
  /** The person being changed: cannot be their own manager. */
  employeeId: string
  value: string
  /** The name to show for {@code value} before the person is searched for (from the saved job). */
  currentLabel?: string
  onChange: (id: string) => void
}

/** Search people by name or number, then pick one. */
export function ManagerPicker({ employeeId, value, currentLabel, onChange }: Props) {
  const { t } = useTranslation()
  const [typed, setTyped] = useState('')
  const [search, setSearch] = useState('')
  useEffect(() => {
    const timer = setTimeout(() => setSearch(typed.trim()), 300)
    return () => clearTimeout(timer)
  }, [typed])
  const found = useQuery({
    queryKey: ['employees', 'manager-search', search],
    enabled: search.length >= 2,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: search, size: 10 } } })
      return data?.items ?? []
    },
  })
  const choices = (found.data ?? []).filter((e) => e.id !== employeeId && e.status !== 'EXITED')
  return (
    <div className="flex flex-col gap-2">
      <Field
        label={t('employees.job.manager')}
        type="search"
        value={typed}
        placeholder={t('employees.job.managerSearch')}
        onChange={(event) => setTyped(event.target.value)}
      />
      <SelectField label={t('employees.job.managerChoose')} value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">{t('employees.job.noManager')}</option>
        {value && !choices.some((e) => e.id === value) && <option value={value}>{currentLabel ?? value}</option>}
        {choices.map((e) => (
          <option key={e.id} value={e.id}>
            {e.name} ({e.employeeNumber})
          </option>
        ))}
      </SelectField>
      {search.length >= 2 && found.isSuccess && choices.length === 0 && (
        <p className="text-sm text-muted-foreground">{t('employees.noMatch')}</p>
      )}
    </div>
  )
}
