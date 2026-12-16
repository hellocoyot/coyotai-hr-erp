import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The signed-in person, or null. Also gives the browser its CSRF cookie. */
export function useMe() {
  return useQuery({
    queryKey: ['me'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/auth/me')
      if (response.status === 401) return null
      if (!data) throw new Error('server unavailable')
      return data
    },
  })
}
