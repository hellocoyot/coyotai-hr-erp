import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

export function usePlans() {
  return useQuery({
    queryKey: ['platform', 'plans'],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/plans')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}

export function useModuleCodes() {
  return useQuery({
    queryKey: ['platform', 'modules'],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/modules')
      if (!data) throw new Error('unavailable')
      return data
    },
    staleTime: Infinity,
  })
}

/** Turns a failed request into the server's error code, for a translated message. */
export function failure(error: unknown, response: Response) {
  if (response.ok) return undefined
  return (error as { code?: string } | undefined)?.code ?? 'unknown'
}
