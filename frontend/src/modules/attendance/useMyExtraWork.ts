import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The extra work asked of me: the coming days and the last two months, latest first. */
export const useMyExtraWork = () =>
  useQuery({
    queryKey: ['me', 'extra-work'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/attendance/extra-work')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
