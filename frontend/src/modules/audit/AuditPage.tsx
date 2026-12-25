import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { Field, SelectField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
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
  const list = (
    <dl className="mt-2 grid gap-x-4 gap-y-1 rounded-lg bg-muted/70 px-3.5 py-2.5 text-xs sm:grid-cols-[max-content_minmax(0,1fr)]">
      {rows.map(([field, change]) => (
        <div key={field} className="contents">
          <dt className="text-muted-foreground">{words(field)}</dt>
          <dd className="min-w-0 break-words">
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
  // What was before and after a change is why people come here. A new or deleted record lists every value, so that waits for a tap.
  if (entry.action === 'UPDATE') return list
  return (
    <details className="mt-1.5">
      <summary className="w-fit cursor-pointer text-xs font-semibold text-accent-foreground">{t('audit.details')}</summary>
      {list}
    </details>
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
  const person = useSettled(actor.trim())

  const types = useQuery({
    queryKey: ['audit', 'types'],
    queryFn: async () => (await api.GET('/api/v1/audit/entity-types')).data ?? [],
  })
  const log = useQuery({
    queryKey: ['audit', entityType, person, from, to, page],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/audit', {
        params: {
          query: {
            entityType: entityType || undefined,
            actor: person || undefined,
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
      <Card className="grid gap-4 p-4 sm:grid-cols-2 sm:p-5 lg:grid-cols-4">
        <SelectField label={t('audit.type')} value={entityType} onChange={(e) => reset(setEntityType)(e.target.value)}>
          <option value="">{t('audit.allTypes')}</option>
          {types.data?.map((type) => (
            <option key={type} value={type}>
              {type}
            </option>
          ))}
        </SelectField>
        <Field label={t('audit.person')} type="search" value={actor} onChange={(e) => reset(setActor)(e.target.value)} />
        <Field label={t('audit.from')} type="date" value={from} onChange={(e) => reset(setFrom)(e.target.value)} />
        <Field label={t('audit.to')} type="date" value={to} onChange={(e) => reset(setTo)(e.target.value)} />
      </Card>

      {log.isPending && <Skeleton className="h-40 w-full" />}
      {log.isError && <p role="alert">{t('error.unknown')}</p>}
      {log.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {log.data.items.length === 0 && <p className="p-8 text-center text-muted-foreground">{t('audit.none')}</p>}
          <ul className="divide-y">
            {log.data.items.map((entry) => (
              <li key={entry.id} className="flex flex-col gap-x-4 gap-y-1.5 px-4 py-3.5 text-sm sm:flex-row sm:px-5">
                <span className="sm:w-20 sm:shrink-0">
                  <Badge variant={entry.action === 'DELETE' ? 'destructive' : entry.action === 'CREATE' ? 'success' : entry.action === 'UPDATE' ? 'info' : 'secondary'}>{t(`audit.action.${entry.action}`)}</Badge>
                </span>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-baseline justify-between gap-x-4">
                    <span className="min-w-0 font-semibold break-words">{entry.summary ?? entry.entityType}</span>
                    <span className="text-muted-foreground tabular-nums">{when(entry.at)}</span>
                  </div>
                  <p className="break-words text-muted-foreground">{entry.actor ?? t('audit.system')}</p>
                  <Changes entry={entry} />
                </div>
              </li>
            ))}
          </ul>
          <Pager page={page} pages={pages} onPage={setPage} />
        </Card>
      )}
    </>
  )
}
