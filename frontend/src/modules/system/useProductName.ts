import { useQuery } from '@tanstack/react-query'
import { useEffect } from 'react'
import { api } from '../../api/client'

/** The product name comes from server configuration. */
export function useProductName() {
  const { data } = useQuery({
    queryKey: ['system-info'],
    queryFn: async () => (await api.GET('/api/v1/system/info')).data ?? null,
    staleTime: Infinity,
  })
  useEffect(() => {
    if (data) document.title = data.name
  }, [data])
  return data?.name ?? ''
}
