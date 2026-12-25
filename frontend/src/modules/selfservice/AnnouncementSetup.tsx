import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Eye, Megaphone, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useJobChoices } from '../employee/useJobChoices'
import { AnnouncementForm, type AnnouncementMode } from './AnnouncementForm'
import type { AnnouncementView } from './announcementValues'
import { EmptyState } from '../../components/EmptyState'

/** Who it is meant for and who has opened it. */
function Readers({ announcement }: { announcement: AnnouncementView }) {
  const { t } = useTranslation()
  const readers = useQuery({
    queryKey: ['announcements', announcement.id, 'readers'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/announcements/{id}/readers', { params: { path: { id: announcement.id } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (readers.isPending) return <Skeleton className="m-4 h-24" />
  if (readers.isError) return <p role="alert" className="px-4">{t('error.unknown')}</p>
  const list = (title: string, people: { employeeId: string; name: string; employeeNumber: string }[]) => (
    <section className="flex flex-col gap-1">
      <h3 className="font-medium">{title}</h3>
      {people.length === 0 ? (
        <p className="text-sm text-muted-foreground">{t('me.announcements.nobody')}</p>
      ) : (
        <ul className="flex flex-col gap-1 text-sm">
          {people.map((p) => (
            <li key={p.employeeId}>
              {p.name} <span className="text-muted-foreground">{p.employeeNumber}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
  return (
    <div className="flex flex-col gap-5 px-5 pb-6">
      {list(t('me.announcements.readBy', { count: readers.data.read.length }), readers.data.read)}
      {list(t('me.announcements.notReadBy', { count: readers.data.notRead.length }), readers.data.notRead)}
    </div>
  )
}

/** Setup → Announcements: post, change and switch off announcements, and see who has read each one. */
export function AnnouncementSetup() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const choices = useJobChoices()
  const [mode, setMode] = useState<AnnouncementMode>()
  const [reading, setReading] = useState<AnnouncementView>()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const list = useQuery({
    queryKey: ['announcements'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/announcements')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const names = new Map<string, string>(
    [...(choices.data?.legalEntities ?? []), ...(choices.data?.branches ?? []), ...(choices.data?.departments ?? [])].map((x) => [x.id, x.name]),
  )
  const toggle = useMutation({
    mutationFn: async (p: { id: string; active: boolean }) => {
      const { response } = await api.PUT('/api/v1/announcements/{id}/active', { params: { path: { id: p.id } }, body: { active: p.active } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => toast.success(t('me.announcements.saved')),
    onError: () => toast.error(t('error.unknown')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['announcements'] }).then(() => queryClient.invalidateQueries({ queryKey: ['me'] })),
  })
  return (
    <>
      <PageHeader
        title={t('setup.tabs.announcements')}
        description={t('me.announcements.setupAbout')}
        action={
          <Button onClick={() => setMode({ kind: 'add' })}>
            <Plus aria-hidden />
            {t('me.announcements.add')}
          </Button>
        }
      />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && list.data.length === 0 && <EmptyState icon={Megaphone}>{t('me.announcements.setupNone')}</EmptyState>}
      {list.isSuccess && list.data.length > 0 && (
        <ListCard label={t('setup.tabs.announcements')}>
          {list.data.map((a) => (
            <ListRow
              key={a.id}
              icon={Megaphone}
              title={a.title}
              off={!a.active}
              badges={!a.active && <Badge variant="outline">{t('me.announcements.off')}</Badge>}
              actions={
                <>
                  <Button size="sm" variant="outline" onClick={() => setReading(a)}>
                    {t('me.announcements.whoRead')}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setMode({ kind: 'edit', announcement: a })}>
                    {t('employees.docs.change')}
                  </Button>
                  <Button size="sm" variant="ghost" className="text-muted-foreground" disabled={toggle.isPending} onClick={() => toggle.mutate({ id: a.id, active: !a.active })}>
                    {t(a.active ? 'me.policies.switchOff' : 'me.policies.switchOn')}
                  </Button>
                </>
              }
            >
              <p className="mt-0.5 line-clamp-2 break-words whitespace-pre-line">{a.body}</p>
              <p className="mt-1.5 break-words text-muted-foreground">
                {a.scopeType === 'COMPANY' ? t('me.policies.scope.COMPANY') : `${t(`me.policies.scope.${a.scopeType}`)}: ${names.get(a.scopeId ?? '') ?? ''}`} ·{' '}
                {t('me.announcements.posted', { date: formatDate(a.postedAt.slice(0, 10), dateFormat) })}
                {a.expiresOn && ` · ${t('me.announcements.until', { date: formatDate(a.expiresOn, dateFormat) })}`}
                {a.fileName && (
                  <>
                    {' · '}
                    <a className="font-medium text-accent-foreground underline-offset-4 hover:underline" href={`/api/v1/announcements/${a.id}/file`} download>
                      {a.fileName}
                    </a>
                  </>
                )}
              </p>
              <p className="mt-1.5 flex items-center gap-1.5 font-medium">
                <Eye aria-hidden className="size-4 text-primary" />
                {t('me.announcements.readCount', { read: a.readCount, total: a.recipients })}
              </p>
            </ListRow>
          ))}
        </ListCard>
      )}
      <Sheet open={!!mode} onOpenChange={(open) => !open && setMode(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{mode ? t(`me.announcements.dialog.${mode.kind}`) : ''}</SheetTitle>
          </SheetHeader>
          {mode && <AnnouncementForm key={mode.kind === 'edit' ? mode.announcement.id : 'add'} mode={mode} close={() => setMode(undefined)} />}
        </SheetContent>
      </Sheet>
      <Sheet open={!!reading} onOpenChange={(open) => !open && setReading(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{reading?.title}</SheetTitle>
          </SheetHeader>
          {reading && <Readers announcement={reading} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
