import { useQuery } from '@tanstack/react-query'
import { Building2, CircleOff, CirclePause, LogIn, UsersRound } from 'lucide-react'
import { type ReactNode, useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { NumberCard } from '../../components/NumberCard'
import { PageHeader } from '../../components/PageHeader'

function Part({ title, className, children }: { title: string; className: string; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="text-lg font-semibold">
        {title}
      </h2>
      <div className={`grid gap-3 sm:gap-4 ${className}`}>{children}</div>
    </section>
  )
}

/** Platform → Usage: how many companies there are, and how many people use the product. */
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
  const u = usage.data

  return (
    <div className="flex flex-col gap-7">
      <PageHeader title={t('platform.usage')} description={t('platform.usageAbout')} />
      {usage.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {usage.isError && <p role="alert">{t('error.unknown')}</p>}
      {u && (
        <>
          <Part title={t('platform.companies')} className="grid-cols-2 sm:grid-cols-3 max-sm:*:first:col-span-2">
            <NumberCard label={t('platform.usageLabel.active')} value={u.active} icon={Building2} />
            <NumberCard label={t('platform.usageLabel.suspended')} value={u.suspended} icon={CirclePause} />
            <NumberCard label={t('platform.usageLabel.closed')} value={u.closed} icon={CircleOff} />
          </Part>
          <Part title={t('platform.peopleLabel')} className="grid-cols-2">
            <NumberCard label={t('platform.usageLabel.people')} value={u.people} icon={UsersRound} />
            <NumberCard label={t('platform.usageLabel.signedIn')} value={u.signedInLast30Days} icon={LogIn} />
          </Part>
        </>
      )}
    </div>
  )
}
