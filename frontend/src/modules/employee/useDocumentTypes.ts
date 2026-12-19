import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The kinds of document a person may add: switched-on ones the person is allowed to use. */
export function useDocumentTypes() {
  return useQuery({
    queryKey: ['document-types'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/document-types')
      if (!data) throw new Error('unavailable')
      return data
    },
    staleTime: 60_000,
  })
}
