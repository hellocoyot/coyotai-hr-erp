import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import { useCompanies } from './useCompanies'

/** Shows the company in use; a list appears only for people who belong to several. */
export function CompanySwitcher() {
  const { t } = useTranslation()
  const id = useId()
  const queryClient = useQueryClient()
  const mine = useCompanies()
  const choose = useMutation({
    mutationFn: async (companyId: string) => {
      const { response } = await api.POST('/api/v1/companies/active', { body: { companyId } })
      if (!response.ok) throw new Error('not allowed')
    },
    // Everything on screen may belong to the previous company, so load it all again.
    onSettled: () => queryClient.resetQueries({ predicate: (query) => query.queryKey[0] !== 'me' }),
  })

  if (mine.data?.viewAs) return <p className="truncate font-semibold">{mine.data.viewAs.companyName}</p>
  if (!mine.data || mine.data.companies.length === 0) return null
  if (mine.data.companies.length === 1) {
    return <p className="truncate font-semibold">{mine.data.companies[0].name}</p>
  }
  return (
    <div className="flex items-center gap-2">
      <label htmlFor={id} className="sr-only">
        {t('company.label')}
      </label>
      <select
        id={id}
        className="h-10 w-full max-w-60 truncate rounded-lg border border-input bg-background px-3 text-sm font-semibold outline-none hover:border-primary/50 focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/25"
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
        <p role="alert" className="text-sm text-destructive">
          {t('error.unknown')}
        </p>
      )}
    </div>
  )
}
