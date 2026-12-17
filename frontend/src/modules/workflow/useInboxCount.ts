import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'
import { useCompanies } from '../tenancy/useCompanies'

/** How many requests wait for the signed-in person. Shown on the menu. */
export function useInboxCount() {
  const active = useCompanies().data?.activeId
  return useQuery({
    queryKey: ['approvals', 'count'],
    enabled: !!active,
    refetchInterval: 30_000,
    queryFn: async () => (await api.GET('/api/v1/approvals/inbox/count')).data?.count ?? 0,
  })
}
