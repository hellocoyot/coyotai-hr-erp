import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api/client'
import { Refused } from './leaveValues'

export function useMyKinds() {
  return useQuery({
    queryKey: ['me', 'leave', 'kinds'],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/me/leave/kinds')
      if (!data) throw new Refused(error)
      return data
    },
  })
}

export function useMyRequests() {
  return useQuery({
    queryKey: ['me', 'leave', 'requests'],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/me/leave/requests')
      if (!data) throw new Refused(error)
      return data
    },
  })
}

/** After a change: balances, requests and the days of My attendance are read again, and the list of my requests. */
export function useRefreshLeave() {
  const client = useQueryClient()
  return async () => {
    await Promise.all([client.invalidateQueries({ queryKey: ['me'] }), client.invalidateQueries({ queryKey: ['approvals'] })])
  }
}
