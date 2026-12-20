import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The company's shifts. */
export const useShifts = () =>
  useQuery({
    queryKey: ['shifts'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/shifts')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
