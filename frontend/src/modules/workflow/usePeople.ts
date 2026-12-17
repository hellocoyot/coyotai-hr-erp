import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The people of the company, for choosing a stand-in or a named approver. */
export function usePeople() {
  return useQuery({
    queryKey: ['approvals', 'people'],
    queryFn: async () => (await api.GET('/api/v1/approvals/people')).data ?? [],
  })
}
