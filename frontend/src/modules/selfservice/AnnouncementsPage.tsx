import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, Megaphone } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { EmptyState } from '../../components/EmptyState'

/** Me → Announcements: what HR has posted for me. Opening one marks it read. */
export function AnnouncementsPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const list = useQuery({
    queryKey: ['me', 'announcements'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/announcements/mine')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const markRead = useMutation({
    mutationFn: async (id: string) => {
      const { response } = await api.POST('/api/v1/announcements/{id}/read', { params: { path: { id } } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['me'] }),
  })
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.announcements.title')} description={t('me.announcements.about')} />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && list.data.length === 0 && <EmptyState icon={Megaphone}>{t('me.announcements.none')}</EmptyState>}
      {list.isSuccess &&
        list.data.map((a) => (
          <Card key={a.id} className="gap-0 p-0">
            <details
              className="group"
              onToggle={(event) => {
                if ((event.currentTarget as HTMLDetailsElement).open && !a.read && !markRead.isPending) markRead.mutate(a.id)
              }}
            >
              <summary className="flex cursor-pointer items-center gap-2 px-4 py-3.5 sm:px-5">
                <span className="min-w-0 flex-1">
                  <span className={`block break-words ${a.read ? 'font-medium' : 'font-semibold'}`}>{a.title}</span>
                  <span className="block text-sm text-muted-foreground">{t('me.announcements.posted', { date: formatDate(a.postedAt.slice(0, 10), dateFormat) })}</span>
                </span>
                {!a.read && <Badge>{t('me.announcements.new')}</Badge>}
              </summary>
              <div className="flex flex-col gap-3 border-t px-4 py-3.5 sm:px-5">
                <p className="text-sm break-words whitespace-pre-line">{a.body}</p>
                {a.expiresOn && <p className="text-xs text-muted-foreground">{t('me.announcements.until', { date: formatDate(a.expiresOn, dateFormat) })}</p>}
                {a.fileName && (
                  <a className="flex items-center gap-2 text-sm underline-offset-4 hover:underline" href={`/api/v1/announcements/${a.id}/file`} download>
                    <Download aria-hidden className="size-4" />
                    {a.fileName}
                  </a>
                )}
              </div>
            </details>
          </Card>
        ))}
    </div>
  )
}
