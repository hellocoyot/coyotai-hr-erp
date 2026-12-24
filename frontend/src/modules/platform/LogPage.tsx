import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'

const SIZE = 25

export function LogPage() {
  const { t, i18n } = useTranslation()
  const [page, setPage] = useState(0)
  const log = useQuery({
    queryKey: ['platform', 'log', page],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/log', { params: { query: { page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const when = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' })
  const pages = Math.max(1, Math.ceil((log.data?.total ?? 0) / SIZE))

  return (
    <>
      <PageHeader title={t('platform.log')} description={t('platform.logAbout')} />
      {log.isPending && <Skeleton className="h-40 w-full" />}
      {log.isError && <p role="alert">{t('error.unknown')}</p>}
      {log.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {log.data.items.length === 0 && <p className="p-8 text-center text-muted-foreground">{t('setup.empty')}</p>}
          <ul className="divide-y">
            {log.data.items.map((entry, index) => (
              <li key={`${entry.at}-${index}`} className="flex flex-col gap-0.5 px-4 py-3.5 sm:px-5 text-sm">
                <p className="font-medium">
                  {t(`platform.action.${entry.action}`, entry.action)}
                  {entry.company && <span className="font-normal text-muted-foreground"> · {entry.company}</span>}
                </p>
                {entry.detail && <p className="text-muted-foreground">{entry.detail}</p>}
                {entry.reason && <p className="text-muted-foreground">{t('platform.reasonIs', { reason: entry.reason })}</p>}
                <p className="text-xs text-muted-foreground">
                  {when.format(new Date(entry.at))}
                  {entry.actor && ` · ${entry.actor}`}
                </p>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {pages > 1 && (
        <div className="flex items-center justify-between text-sm">
          <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>
            {t('platform.previous')}
          </Button>
          <span>{t('platform.pageOf', { page: page + 1, pages })}</span>
          <Button variant="outline" size="sm" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            {t('platform.next')}
          </Button>
        </div>
      )}
    </>
  )
}
