import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { FILTERS, type Filter, type HistoryLine, matches } from './historyValues'

/** A timeline of every change to the person, newest first, worked out from the job and pay records. */
export function HistoryTab({ employeeId }: { employeeId: string }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const [filter, setFilter] = useState<Filter>('all')
  const history = useQuery({
    queryKey: ['employees', employeeId, 'history'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/history', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  if (history.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  if (history.isError) return <p role="alert">{t('error.unknown')}</p>

  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings.data?.timeFormat ?? 'H12'
  const lines = history.data.lines.filter((line) => matches(filter, line))

  return (
    <Card className="gap-4 p-5">
      <div>
        <h2 className="font-semibold">{t('employees.history.title')}</h2>
        <p className="text-sm text-muted-foreground">{t('employees.history.about')}</p>
      </div>
      <div role="group" aria-label={t('employees.history.filter')} className="flex flex-wrap gap-2">
        {FILTERS.map((name) => (
          <button
            key={name}
            type="button"
            aria-pressed={filter === name}
            className={`rounded-full border px-3 py-1 text-sm ${filter === name ? 'border-primary bg-primary text-primary-foreground' : 'text-muted-foreground hover:text-foreground'}`}
            onClick={() => setFilter(name)}
          >
            {t(`employees.history.filters.${name}`)}
          </button>
        ))}
      </div>
      {lines.length === 0 ? (
        <p className="text-sm text-muted-foreground">{t('employees.history.empty')}</p>
      ) : (
        <ol className="flex flex-col">
          {lines.map((line, index) => (
            <li key={`${line.kind}-${line.date}-${index}`} className="flex flex-col gap-0.5 border-s-2 border-primary/30 pb-4 ps-4 last:pb-0">
              <p className="text-sm text-muted-foreground">
                {formatDate(line.date, dateFormat)}
                {line.upcoming && <span className="ms-2 font-medium text-amber-700">{t('employees.history.upcoming')}</span>}
              </p>
              <p className="font-medium break-words">{describe(line, t)}</p>
              {line.reason && <p className="text-sm break-words">{t('employees.history.reasonLine', { reason: line.reason })}</p>}
              {(line.enteredBy || line.enteredAt) && (
                <p className="text-sm text-muted-foreground">
                  {t('employees.history.entered', {
                    who: line.enteredBy ?? t('employees.history.someone'),
                    when: line.enteredAt ? `${formatDate(new Date(line.enteredAt), dateFormat)}, ${formatTime(new Date(line.enteredAt), timeFormat)}` : '',
                  })}
                </p>
              )}
            </li>
          ))}
        </ol>
      )}
    </Card>
  )
}

function describe(line: HistoryLine, t: TFunction): string {
  const from = line.kind === 'STATUS' && line.from ? t(`employees.job.statuses.${line.from}`) : line.from
  const to = line.kind === 'STATUS' && line.to ? t(`employees.job.statuses.${line.to}`) : line.to
  const key = `employees.history.lines.${line.kind}${line.kind === 'PAY_SET' ? (to ? '_amount' : '') : from ? '' : '_first'}`
  return t(key, { from, to })
}
