import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api, errorCode } from '../../api/client'

export function useInvite(done?: () => void) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (body: { email: string; fullName: string }) => {
      const { error, response } = await api.POST('/api/v1/company/members', { body })
      if (response.status === 409) throw new Error('member.exists')
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      toast.success(t('access.sent'))
      await queryClient.invalidateQueries({ queryKey: ['organization', 'people'] })
      done?.()
    },
  })
}
