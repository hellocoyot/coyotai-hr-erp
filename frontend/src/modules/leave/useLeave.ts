import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The company's kinds of leave, in their order. Everything of the leave set-up is stored under the key "leave". */
export function useLeaveTypes() {
  return useQuery({
    queryKey: ['leave', 'types'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/leave-types')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}

/** Each legal company with its leave year and new joiner rule. */
export function useLeaveSettings() {
  return useQuery({
    queryKey: ['leave', 'settings'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/leave-settings')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}

export function useLeavePolicies() {
  return useQuery({
    queryKey: ['leave', 'policies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/leave-policies')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}
