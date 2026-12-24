import { useQuery } from '@tanstack/react-query'
import { BookOpen, Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { EmptyState } from '../../components/EmptyState'

/** Me → Policies: the policy files meant for me. */
export function PoliciesPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const policies = useQuery({
    queryKey: ['me', 'policies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/policies/mine')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.policies.title')} description={t('me.policies.about')} />
      {policies.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {policies.isError && <p role="alert">{t('error.unknown')}</p>}
      {policies.isSuccess && policies.data.length === 0 && <EmptyState icon={BookOpen}>{t('me.policies.none')}</EmptyState>}
      {policies.isSuccess && policies.data.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="divide-y">
            {policies.data.map((p) => (
              <li key={p.id} className="flex items-start justify-between gap-3 px-4 py-3.5 sm:px-5">
                <div className="min-w-0">
                  <p className="font-medium break-words">{p.title}</p>
                  {p.note && <p className="text-sm break-words whitespace-pre-line">{p.note}</p>}
                  <p className="text-sm text-muted-foreground">{t('me.policies.updated', { date: formatDate(p.fileUploadedAt.slice(0, 10), dateFormat) })}</p>
                </div>
                <a className="shrink-0 rounded-md p-2 hover:bg-muted" href={`/api/v1/policies/${p.id}/file`} download aria-label={t('me.policies.download', { title: p.title })}>
                  <Download aria-hidden className="size-5" />
                </a>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </div>
  )
}
