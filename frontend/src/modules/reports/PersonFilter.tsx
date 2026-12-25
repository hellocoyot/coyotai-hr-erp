import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import { PersonSearch } from '../employee/PersonSearch'
import { useTeam } from '../employee/useTeam'
import { useCan } from '../tenancy/useCompanies'

/** A report's filter for one person. A saved view keeps only the person's id, so the name is looked up then. */
export function PersonFilter({ label, value, onChange }: { label: string; value: string; onChange: (id: string) => void }) {
  const { t } = useTranslation()
  const [chosen, setChosen] = useState({ id: '', label: '' })
  const seesAll = useCan('employee.view')
  const unknown = value !== '' && value !== chosen.id
  const record = useQuery({
    queryKey: ['employees', 'person-name', value],
    enabled: unknown && seesAll,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees/{id}', { params: { path: { id: value } } })
      if (!data) throw new Error('unavailable')
      return `${data.name} (${data.employeeNumber})`
    },
  })
  const team = useTeam(unknown && !seesAll)
  const name = unknown ? (record.data ?? team.data?.find((p) => p.id === value)?.name ?? t('reports.onePerson')) : chosen.label
  return (
    <PersonSearch
      label={label}
      value={value}
      valueLabel={name}
      emptyLabel={t('reports.any')}
      onChange={(id, text) => {
        setChosen({ id, label: text })
        onChange(id)
      }}
    />
  )
}
