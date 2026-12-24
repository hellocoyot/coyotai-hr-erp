import { useQuery } from '@tanstack/react-query'
import { Download, FileText } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { EmptyState } from '../../components/EmptyState'

/** Me → My letters: every letter HR made for me, with a download. */
export function MyLettersPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const letters = useQuery({
    queryKey: ['me', 'letters'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/letters')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.letters.title')} description={t('me.letters.about')} />
      {letters.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {letters.isError && <p role="alert">{t('error.unknown')}</p>}
      {letters.isSuccess && letters.data.items.length === 0 && <EmptyState icon={FileText}>{t('me.letters.none')}</EmptyState>}
      {letters.isSuccess && letters.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="divide-y">
            {letters.data.items.map((l) => (
              <li key={l.id} className="flex items-start justify-between gap-3 px-4 py-3.5 sm:px-5">
                <div className="min-w-0">
                  <p className="font-medium break-words">{t(`letters.kind.${l.kind}`)}</p>
                  <p className="text-sm text-muted-foreground">
                    {l.reference} · {formatDate(l.issuedOn, dateFormat)}
                  </p>
                </div>
                <a className="shrink-0 rounded-md p-2 hover:bg-muted" href={`/api/v1/me/letters/${l.id}/file`} download aria-label={t('letters.download', { reference: l.reference })}>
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
