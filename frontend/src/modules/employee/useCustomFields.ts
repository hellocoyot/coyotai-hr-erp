import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The company's own fields on employee profiles (the people who manage them also get the switched-off ones). */
export function useCustomFields() {
  return useQuery({
    queryKey: ['custom-fields'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/custom-fields')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}
