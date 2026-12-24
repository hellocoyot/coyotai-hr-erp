import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import { Field, SelectField } from '../../components/Form'

type Props = {
  label: string
  /** The chosen person's id; empty for nobody. */
  value: string
  /** The name to show for {@code value} before it is searched for. */
  valueLabel?: string
  /** Leaves room for "nobody" (a filter) with this wording. */
  emptyLabel?: string
  onChange: (id: string, label: string) => void
}

/** Search people by name or number, then pick one. Needs the employee view permission to find anyone. */
export function PersonSearch({ label, value, valueLabel, emptyLabel, onChange }: Props) {
  const { t } = useTranslation()
  const [typed, setTyped] = useState('')
  const [search, setSearch] = useState('')
  useEffect(() => {
    const timer = setTimeout(() => setSearch(typed.trim()), 300)
    return () => clearTimeout(timer)
  }, [typed])
  const found = useQuery({
    queryKey: ['employees', 'person-search', search],
    enabled: search.length >= 2,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: search, size: 10 } } })
      return data?.items ?? []
    },
  })
  const choices = found.data ?? []
  return (
    <div className="grid items-start gap-3 sm:grid-cols-2">
      <Field label={label} type="search" value={typed} placeholder={t('time.punch.personSearch')} onChange={(event) => setTyped(event.target.value)} />
      <SelectField
        label={t('time.punch.personChoose')}
        value={value}
        onChange={(event) => {
          const chosen = choices.find((e) => e.id === event.target.value)
          onChange(event.target.value, chosen ? `${chosen.name} (${chosen.employeeNumber})` : '')
        }}
      >
        {emptyLabel !== undefined && <option value="">{emptyLabel}</option>}
        {emptyLabel === undefined && !value && <option value="" />}
        {value && !choices.some((e) => e.id === value) && <option value={value}>{valueLabel ?? value}</option>}
        {choices.map((e) => (
          <option key={e.id} value={e.id}>
            {e.name} ({e.employeeNumber})
          </option>
        ))}
      </SelectField>
      {search.length >= 2 && found.isSuccess && choices.length === 0 && <p className="text-sm text-muted-foreground sm:col-span-2">{t('employees.noMatch')}</p>}
    </div>
  )
}
