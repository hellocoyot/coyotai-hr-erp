import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The person's companies, the one in use, and what they may do there. */
export function useCompanies() {
  return useQuery({
    queryKey: ['companies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/companies/mine')
      if (!data) throw new Error('companies unavailable')
      return data
    },
  })
}

/** Only decides what to show; the server checks every request itself. */
export function useCan(permission: string) {
  return useCompanies().data?.permissions.includes(permission) ?? false
}
