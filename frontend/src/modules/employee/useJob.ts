import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** An employee's job today and the next change to it. */
export function useJob(employeeId: string | undefined) {
  return useQuery({
    queryKey: ['employees', employeeId, 'job'],
    enabled: !!employeeId,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/job', { params: { path: { id: employeeId! } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
}
