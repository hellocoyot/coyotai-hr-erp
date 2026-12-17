import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The company's profile and settings: date and time style, week start, employee numbers. */
export function useCompanySettings() {
  return useQuery({
    queryKey: ['company-settings'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/company/settings')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}
