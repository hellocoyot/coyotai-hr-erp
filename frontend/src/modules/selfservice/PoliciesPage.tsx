import { useQuery } from '@tanstack/react-query'
import { BookOpen, Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { IconTile } from '../../components/IconTile'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'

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
        <ul className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {policies.data.map((p) => (
            <li key={p.id} className="min-w-0">
              <Card className="h-full gap-0 overflow-hidden py-0">
                <div className="flex flex-1 items-start gap-3.5 p-5">
                  <IconTile icon={BookOpen} />
                  <div className="min-w-0 self-center">
                    <h2 className="leading-snug font-semibold break-words">{p.title}</h2>
                    {p.note && <p className="mt-1 text-sm break-words whitespace-pre-line text-muted-foreground">{p.note}</p>}
                  </div>
                </div>
                <div className="flex items-center justify-between gap-3 border-t bg-muted/60 px-5 py-3">
                  <p className="text-sm text-muted-foreground tabular-nums">{t('me.policies.updated', { date: formatDate(p.fileUploadedAt.slice(0, 10), dateFormat) })}</p>
                  <Button asChild variant="outline" size="sm">
                    <a href={`/api/v1/policies/${p.id}/file`} download aria-label={t('me.policies.download', { title: p.title })}>
                      <Download aria-hidden />
                      {t('letters.col.download')}
                    </a>
                  </Button>
                </div>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
