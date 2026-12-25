import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Building2, Eye, type LucideIcon, Package, ScrollText, Timer, UserCog } from 'lucide-react'
import type { TFunction } from 'i18next'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { EmptyState } from '../../components/EmptyState'
import { IconTile } from '../../components/IconTile'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'

type Entry = components['schemas']['Entry']

const SIZE = 25

/** The picture of an entry, by the first word of its action ("plan.created"). */
const ICONS: Record<string, LucideIcon> = { company: Building2, plan: Package, support: Eye, team: UserCog, job: Timer }

/** The entries of one page under the day they happened on, in the reader's own time zone; the order is kept. */
function byDay(entries: Entry[], name: (at: Date) => string) {
  const days: { name: string; entries: Entry[] }[] = []
  for (const entry of entries) {
    const day = name(new Date(entry.at))
    if (days.at(-1)?.name === day) days.at(-1)!.entries.push(entry)
    else days.push({ name: day, entries: [entry] })
  }
  return days
}

/** "workflow.reminders: OK" becomes "Approval reminders: Worked", as on the Scheduled jobs page. */
function jobRun(detail: string, t: TFunction) {
  const [, name, status] = /^(\S+): (\w+)$/.exec(detail) ?? []
  if (!name) return detail
  return `${t(`platform.jobs.names.${name.replace('.', '_')}`, name)}: ${t(`platform.jobs.status.${status}`, status)}`
}

/** Platform → Support log: everything done in the platform area, latest on top. */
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
    placeholderData: keepPreviousData,
  })
  const day = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'full' })
  const time = new Intl.DateTimeFormat(i18n.language, { timeStyle: 'short' })

  return (
    <>
      <PageHeader title={t('platform.log')} description={t('platform.logAbout')} />
      {log.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-40 w-full" />
        </div>
      )}
      {log.isError && <p role="alert">{t('error.unknown')}</p>}
      {log.isSuccess && log.data.items.length === 0 && <EmptyState icon={ScrollText}>{t('setup.empty')}</EmptyState>}
      {log.isSuccess && log.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          {byDay(log.data.items, (at) => day.format(at)).map((group) => (
            <section key={group.name} aria-label={group.name} className="border-b last:border-b-0">
              <h2 className="border-b bg-muted/70 px-4 py-2.5 font-sans text-xs font-semibold text-muted-foreground sm:px-5">{group.name}</h2>
              <ul className="divide-y">
                {group.entries.map((entry, index) => (
                  <li key={`${entry.at}-${index}`} className="flex items-start gap-3.5 px-4 py-3.5 text-sm sm:px-5">
                    <IconTile icon={ICONS[entry.action.split('.')[0]] ?? ScrollText} />
                    <div className="flex min-w-0 flex-1 flex-wrap justify-between gap-x-6 gap-y-1">
                      <div className="min-w-0 flex-1 basis-64">
                        <p className="font-semibold break-words">
                          {t(`platform.action.${entry.action}`, entry.action)}
                          {entry.company && <span className="font-normal text-muted-foreground"> · {entry.company}</span>}
                        </p>
                        {entry.detail && <p className="break-words text-muted-foreground">{entry.action === 'job.run' ? jobRun(entry.detail, t) : entry.detail}</p>}
                        {entry.reason && <p className="break-words text-muted-foreground">{t('platform.reasonIs', { reason: entry.reason })}</p>}
                      </div>
                      <p className="flex min-w-0 flex-wrap gap-x-2 text-muted-foreground max-sm:w-full sm:max-w-60 sm:flex-col sm:items-end">
                        <time dateTime={entry.at} className="tabular-nums sm:text-foreground">
                          {time.format(new Date(entry.at))}
                        </time>
                        {entry.actor && <span className="min-w-0 break-words">{entry.actor}</span>}
                      </p>
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          ))}
          <Pager page={page} pages={Math.ceil(log.data.total / SIZE)} onPage={setPage} />
        </Card>
      )}
    </>
  )
}
