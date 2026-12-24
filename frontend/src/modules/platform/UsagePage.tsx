import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'

export function UsagePage() {
  const { t } = useTranslation()
  const usage = useQuery({
    queryKey: ['platform', 'usage'],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/usage')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const figures = usage.data && [
    ['active', usage.data.active],
    ['suspended', usage.data.suspended],
    ['closed', usage.data.closed],
    ['people', usage.data.people],
    ['signedIn', usage.data.signedInLast30Days],
  ] as const

  return (
    <>
      <PageHeader title={t('platform.usage')} description={t('platform.usageAbout')} />
      {usage.isPending && <Skeleton className="h-24 w-full" />}
      {usage.isError && <p role="alert">{t('error.unknown')}</p>}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
        {figures?.map(([key, value]) => (
          <Card key={key} className="gap-1 p-5">
            <p className="text-sm text-muted-foreground">{t(`platform.usageLabel.${key}`)}</p>
            <p className="mt-1 font-display text-4xl font-bold tracking-tight tabular-nums">{value}</p>
          </Card>
        ))}
      </div>
    </>
  )
}
