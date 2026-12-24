import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { useCompanies } from '../tenancy/useCompanies'

/** Shown on every screen while a platform admin is looking inside a company. */
export function ViewAsBanner() {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const viewing = useCompanies().data?.viewAs
  const stop = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST('/api/platform/v1/support/current/stop')
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: async () => {
      await queryClient.resetQueries({ predicate: (query) => query.queryKey[0] !== 'me' })
      void navigate('/platform/companies')
    },
    onError: () => toast.error(t('error.unknown')),
  })
  const extend = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/platform/v1/support/current/extend')
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['companies'] }),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  if (!viewing) return null
  const until = new Intl.DateTimeFormat(i18n.language, { timeStyle: 'short' }).format(new Date(viewing.expiresAt))

  return (
    <div role="status" className="flex flex-wrap items-center gap-x-4 gap-y-2 bg-highlight px-4 py-2 text-sm text-highlight-foreground">
      <p className="min-w-0 flex-1">
        <strong>{t('platform.viewingBanner', { name: viewing.companyName })}</strong> {t('platform.viewingDetail', { time: until })}
      </p>
      <div className="flex gap-2">
        <Button variant="outline" size="xs" disabled={extend.isPending} onClick={() => extend.mutate()}>
          {t('platform.addHour')}
        </Button>
        <Button variant="outline" size="xs" disabled={stop.isPending} onClick={() => stop.mutate()}>
          {t('platform.stopViewing')}
        </Button>
      </div>
    </div>
  )
}
