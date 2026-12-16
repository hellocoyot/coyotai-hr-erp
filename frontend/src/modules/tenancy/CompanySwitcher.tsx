import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'

/** Shows the company in use; a list appears only for people who belong to several. */
export function CompanySwitcher() {
  const { t } = useTranslation()
  const id = useId()
  const queryClient = useQueryClient()
  const mine = useQuery({
    queryKey: ['companies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/companies/mine')
      if (!data) throw new Error('companies unavailable')
      return data
    },
  })
  const choose = useMutation({
    mutationFn: async (companyId: string) => {
      const { response } = await api.POST('/api/v1/companies/active', { body: { companyId } })
      if (!response.ok) throw new Error('not allowed')
    },
    // Everything on screen may belong to the previous company, so load it all again.
    onSettled: () => queryClient.resetQueries({ predicate: (query) => query.queryKey[0] !== 'me' }),
  })

  if (!mine.data || mine.data.companies.length === 0) return null
  if (mine.data.companies.length === 1) {
    return <p className="text-center font-medium">{mine.data.companies[0].name}</p>
  }
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium">
        {t('company.label')}
      </label>
      <select
        id={id}
        className="rounded-md border border-gray-300 bg-white px-3 py-2"
        value={mine.data.activeId ?? ''}
        onChange={(event) => choose.mutate(event.target.value)}
      >
        {mine.data.companies.map((company) => (
          <option key={company.id} value={company.id}>
            {company.name}
          </option>
        ))}
      </select>
      {choose.isError && (
        <p role="alert" className="text-sm text-red-700">
          {t('error.unknown')}
        </p>
      )}
    </div>
  )
}
