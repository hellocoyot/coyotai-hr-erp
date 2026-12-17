import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { PageHeader } from '../../components/PageHeader'
import { controlClass } from '../../components/Form'
import { useCompanySettings } from '../company/useCompanySettings'
import { formatDate, formatTime } from '../company/format'

type Entry = components['schemas']['AuditEntry']
const SIZE = 25

/** "employeeIdPrefix" becomes "Employee id prefix". */
const words = (key: string) => {
  const text = key.replace(/([A-Z])/g, ' $1').toLowerCase()
  return text.charAt(0).toUpperCase() + text.slice(1)
}

const shown = (value: unknown, empty: string) => (value === null || value === undefined || value === '' ? empty : String(value))

function Changes({ entry }: { entry: Entry }) {
  const { t } = useTranslation()
  const rows = Object.entries(entry.changes ?? {})
  if (rows.length === 0) return null
  return (
    <dl className="mt-1 grid gap-x-3 gap-y-0.5 text-xs sm:grid-cols-[max-content_1fr]">
      {rows.map(([field, change]) => (
        <div key={field} className="contents">
          <dt className="text-muted-foreground">{words(field)}</dt>
          <dd>
            {change.hidden ? (
              t('audit.hidden')
            ) : entry.action === 'UPDATE' ? (
              <>
                <span className="text-muted-foreground line-through">{shown(change.from, t('audit.empty'))}</span>
                {' → '}
                <span className="font-medium">{shown(change.to, t('audit.empty'))}</span>
              </>
            ) : (
              <span className="font-medium">{shown(change.to ?? change.from, t('audit.empty'))}</span>
            )}
          </dd>
        </div>
      ))}
    </dl>
  )
}

export function AuditPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  const [entityType, setEntityType] = useState('')
  const [actor, setActor] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)

  const types = useQuery({
    queryKey: ['audit', 'types'],
    queryFn: async () => (await api.GET('/api/v1/audit/entity-types')).data ?? [],
  })
  const log = useQuery({
    queryKey: ['audit', entityType, actor, from, to, page],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/audit', {
        params: {
          query: {
            entityType: entityType || undefined,
            actor: actor || undefined,
            from: from ? new Date(`${from}T00:00:00`).toISOString() : undefined,
            // The chosen last day is included.
            to: to ? new Date(new Date(`${to}T00:00:00`).getTime() + 86_400_000).toISOString() : undefined,
            page,
            size: SIZE,
          },
        },
      })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const pages = Math.max(1, Math.ceil((log.data?.total ?? 0) / SIZE))
  const when = (iso: string) => {
    const date = new Date(iso)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }
  const reset = <T,>(set: (value: T) => void) => (value: T) => {
    set(value)
    setPage(0)
  }

  return (
    <>
      <PageHeader title={t('audit.title')} description={t('audit.about')} />
      <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
        <select
          aria-label={t('audit.type')}
          className={controlClass}
          value={entityType}
          onChange={(e) => reset(setEntityType)(e.target.value)}
        >
          <option value="">{t('audit.allTypes')}</option>
          {types.data?.map((type) => (
            <option key={type} value={type}>
              {type}
            </option>
          ))}
        </select>
        <Input
          type="search"
          className="bg-background"
          aria-label={t('audit.person')}
          placeholder={t('audit.person')}
          value={actor}
          onChange={(e) => reset(setActor)(e.target.value)}
        />
        <Input type="date" className="bg-background" aria-label={t('audit.from')} value={from} onChange={(e) => reset(setFrom)(e.target.value)} />
        <Input type="date" className="bg-background" aria-label={t('audit.to')} value={to} onChange={(e) => reset(setTo)(e.target.value)} />
      </div>

      {log.isPending && <Skeleton className="h-40 w-full" />}
      {log.isError && <p role="alert">{t('error.unknown')}</p>}
      {log.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {log.data.items.length === 0 && <p className="p-8 text-center text-muted-foreground">{t('audit.none')}</p>}
          <ul className="divide-y">
            {log.data.items.map((entry) => (
              <li key={entry.id} className="px-4 py-3 text-sm">
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant={entry.action === 'DELETE' ? 'destructive' : 'secondary'}>{t(`audit.action.${entry.action}`)}</Badge>
                  <span className="font-medium">{entry.summary ?? entry.entityType}</span>
                </div>
                <p className="text-xs text-muted-foreground">
                  {entry.actor ?? t('audit.system')} · {when(entry.at)}
                </p>
                <Changes entry={entry} />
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
