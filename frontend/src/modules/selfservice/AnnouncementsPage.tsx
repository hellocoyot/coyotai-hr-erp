import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, Download, FileText, Megaphone, Paperclip } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { EmptyState } from '../../components/EmptyState'
import { IconTile } from '../../components/IconTile'
import { MonthGrid } from '../../components/MonthGrid'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'

type Announcement = components['schemas']['MyAnnouncement']

/** Me → Announcements: what HR has posted for me, the latest one large on top. A tap opens one and marks it read. */
export function AnnouncementsPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  // The chosen one is kept while the sheet slides away, so that its words do not vanish first.
  const [chosen, setChosen] = useState<Announcement>()
  const [open, setOpen] = useState(false)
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
  const read = (a: Announcement) => {
    setChosen(a)
    setOpen(true)
    if (!a.read) markRead.mutate(a.id)
  }
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.announcements.title')} description={t('me.announcements.about')} />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-40 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && list.data.length === 0 && <EmptyState icon={Megaphone}>{t('me.announcements.none')}</EmptyState>}
      {list.isSuccess && list.data.length > 0 && (
        <>
          <Latest announcement={list.data[0]} onOpen={() => read(list.data[0])} />
          {list.data.length > 1 && (
            <section aria-labelledby="earlier" className="flex flex-col gap-4">
              <h2 id="earlier" className="text-[1.0625rem] leading-snug font-semibold">
                {t('me.announcements.earlier')}
              </h2>
              <ul className="grid gap-4 md:grid-cols-2">
                {list.data.slice(1).map((a) => (
                  <Earlier key={a.id} announcement={a} onOpen={() => read(a)} />
                ))}
              </ul>
            </section>
          )}
        </>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full sm:max-w-lg" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle className="pe-8 break-words">{chosen?.title}</SheetTitle>
          </SheetHeader>
          {chosen && (
            <div className="min-h-0 flex-1 overflow-y-auto px-5 pb-6">
              <Reading announcement={chosen} />
            </div>
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}

type Props = { announcement: Announcement; onOpen: () => void }

/** The title opens the announcement, and its button covers the whole card. */
const OPENS = 'text-start break-words outline-none after:absolute after:inset-0 after:rounded-xl focus-visible:after:ring-3 focus-visible:after:ring-inset'

function NewBadge() {
  const { t } = useTranslation()
  return <Badge className="bg-highlight text-highlight-foreground">{t('me.announcements.new')}</Badge>
}

/** The latest announcement, large and dark at the top of the page. */
function Latest({ announcement: a, onOpen }: Props) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
    <Card data-testid="latest-announcement" className="relative gap-0 overflow-hidden border-0 bg-rail p-6 text-white sm:p-8">
      <MonthGrid today={false} className="absolute -end-6 -top-6 h-[170%] opacity-50" />
      <div aria-hidden className="absolute inset-0 bg-linear-to-r from-rail via-rail/80 to-transparent rtl:bg-linear-to-l" />
      <div className="relative flex max-w-2xl flex-col items-start">
        <p className="flex flex-wrap items-center gap-x-3 gap-y-2 text-sm text-rail-foreground tabular-nums">
          {!a.read && <NewBadge />}
          {t('me.announcements.latest', { date: formatDate(new Date(a.postedAt), dateFormat) })}
        </p>
        <h2 className="mt-3 font-display text-2xl leading-tight font-bold tracking-tight sm:text-3xl">{a.title}</h2>
        <p className="mt-3 line-clamp-3 break-words text-rail-foreground">{a.body}</p>
        <div className="mt-6 flex flex-wrap items-center gap-x-5 gap-y-3">
          <button
            type="button"
            aria-label={t('me.announcements.readNamed', { title: a.title })}
            onClick={onOpen}
            className="flex items-center gap-2 rounded-lg bg-white px-5 py-2.5 text-sm font-semibold text-rail outline-none transition-colors hover:bg-accent focus-visible:ring-3 focus-visible:ring-highlight"
          >
            {t('me.announcements.read')}
            <ArrowRight aria-hidden className="size-4 rtl:rotate-180" />
          </button>
          {a.fileName && (
            <span className="flex min-w-0 items-center gap-2 text-sm text-rail-foreground">
              <Paperclip aria-hidden className="size-4 shrink-0" />
              <span className="break-all">{a.fileName}</span>
            </span>
          )}
        </div>
      </div>
    </Card>
  )
}

/** One of the announcements before it, as a card with the start of its message. */
function Earlier({ announcement: a, onOpen }: Props) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
    <li className="min-w-0">
      <Card className="group relative h-full gap-0 overflow-hidden py-0 transition-shadow hover:shadow-md">
        <div className="flex flex-1 items-start gap-4 p-5">
          <IconTile icon={Megaphone} />
          <div className="min-w-0 flex-1">
            <p className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-muted-foreground tabular-nums">
              {formatDate(new Date(a.postedAt), dateFormat)}
              {!a.read && <NewBadge />}
            </p>
            <h3 className="mt-1 text-lg leading-snug font-semibold">
              <button type="button" onClick={onOpen} className={OPENS}>
                {a.title}
              </button>
            </h3>
            <p className="mt-1.5 line-clamp-3 text-sm break-words text-muted-foreground">{a.body}</p>
          </div>
        </div>
        <div className="flex items-center justify-between gap-4 border-t bg-muted/60 px-5 py-3 text-sm">
          <span className="flex min-w-0 items-center gap-2 text-muted-foreground">
            {a.fileName && (
              <>
                <Paperclip aria-hidden className="size-4 shrink-0" />
                <span className="truncate">{a.fileName}</span>
              </>
            )}
          </span>
          {/* The title is the button; this only shows that the card opens. */}
          <span aria-hidden className="flex shrink-0 items-center gap-1.5 font-semibold text-accent-foreground">
            {t('me.announcements.read')}
            <ArrowRight className="size-4 transition-transform group-hover:translate-x-0.5 rtl:rotate-180 rtl:group-hover:-translate-x-0.5" />
          </span>
        </div>
      </Card>
    </li>
  )
}

/** The dates, the whole message and the attached file. The title stands above them. */
function Reading({ announcement: a }: { announcement: Announcement }) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
    <>
      <p className="mt-1.5 flex flex-wrap gap-x-4 gap-y-1 text-sm text-muted-foreground tabular-nums">
        <span>{t('me.announcements.posted', { date: formatDate(new Date(a.postedAt), dateFormat) })}</span>
        {a.expiresOn && <span>{t('me.announcements.until', { date: formatDate(a.expiresOn, dateFormat) })}</span>}
      </p>
      <p className="mt-5 border-t pt-5 leading-relaxed break-words whitespace-pre-line">{a.body}</p>
      {a.fileName && (
        <a
          className="mt-6 flex items-center gap-3.5 rounded-xl border p-3 text-sm outline-none transition-colors hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring"
          href={`/api/v1/announcements/${a.id}/file`}
          download
        >
          <IconTile icon={FileText} />
          <span className="min-w-0 flex-1 font-semibold break-all">{a.fileName}</span>
          <Download aria-hidden className="me-2 size-4 shrink-0 text-muted-foreground" />
        </a>
      )}
    </>
  )
}
