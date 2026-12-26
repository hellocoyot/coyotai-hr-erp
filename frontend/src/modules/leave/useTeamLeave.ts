import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api/client'
import { Refused } from './leaveValues'

/** One person's kinds of leave with their balances, and whether I may change them. */
export function useEmployeeLeave(employeeId: string) {
  return useQuery({
    queryKey: ['employees', employeeId, 'leave'],
    enabled: employeeId !== '',
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/employees/{employeeId}/leave', { params: { path: { employeeId } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
}

/** After HR changed something: the list, the person's balances and days, and my own pages (it may be about me). */
export function useRefreshTeamLeave() {
  const client = useQueryClient()
  return async () => {
    await Promise.all(['leave-requests', 'employees', 'attendance', 'me'].map((key) => client.invalidateQueries({ queryKey: [key] })))
  }
}
