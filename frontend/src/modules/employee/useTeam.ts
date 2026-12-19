import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The signed-in person's direct reports (empty for someone who manages nobody). */
export function useTeam(enabled = true) {
  return useQuery({
    queryKey: ['employees', 'team'],
    enabled,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees/team')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}
