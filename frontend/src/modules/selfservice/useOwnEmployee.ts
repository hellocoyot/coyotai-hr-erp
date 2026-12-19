import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The signed-in person's own employee record; empty (null) for someone who is not an employee, such as a platform user. */
export function useOwnEmployee(enabled = true) {
  return useQuery({
    queryKey: ['employees', 'me'],
    enabled,
    retry: false,
    staleTime: 60_000,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/me')
      if (response.status === 404 || response.status === 403) return null
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
}
