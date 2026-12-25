import { useQuery } from '@tanstack/react-query'
import { ArrowLeftRight, BadgeCheck, Banknote, CalendarCheck, FileSignature, History, LogIn, type LucideIcon, TrendingUp, UserPlus, UserRound } from 'lucide-react'
import { useState } from 'react'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { IconTile } from '../../components/IconTile'
import { SectionCard } from '../../components/SectionCard'
import { Segments } from '../../components/Tabs'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { money } from './jobValues'
import { FILTERS, type Filter, type HistoryLine, matches } from './historyValues'

const ICONS: Record<HistoryLine['kind'], LucideIcon> = {
  CREATED: UserPlus,
  JOINED: LogIn,
  PROMOTION: TrendingUp,
  TRANSFER: ArrowLeftRight,
  MANAGER: UserRound,
  TYPE: FileSignature,
  STATUS: BadgeCheck,
  CONFIRMATION: CalendarCheck,
  PAY_SET: Banknote,
  PAY_REVISED: Banknote,
}

/** A timeline of every change to the person, newest first, worked out from the job and pay records. */
export function HistoryTab({ employeeId }: { employeeId: string }) {
  const { t, i18n } = useTranslation()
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
    <SectionCard icon={History} title={t('employees.history.title')} about={t('employees.history.about')}>
      <Segments
        label={t('employees.history.filter')}
        value={filter}
        onChange={(key) => setFilter(key)}
        items={FILTERS.map((name) => ({ key: name, label: t(`employees.history.filters.${name}`) }))}
      />
      {lines.length === 0 ? (
        <p className="py-6 text-center text-sm text-muted-foreground">{t('employees.history.empty')}</p>
      ) : (
        <ol className="flex flex-col">
          {lines.map((line, index) => (
            // The line down the middle of the pictures joins one change to the one before it.
            <li key={`${line.kind}-${line.date}-${index}`} className="relative flex gap-4 pb-6 before:absolute before:start-5 before:top-10 before:bottom-0 before:w-px before:bg-border last:pb-0 last:before:hidden">
              <IconTile icon={ICONS[line.kind]} />
              <div className="flex min-h-10 min-w-0 flex-1 flex-wrap items-start justify-between gap-x-6 gap-y-0.5 text-sm">
                <div className="order-2 min-w-0 flex-1 basis-72 max-sm:basis-full">
                  <p className="text-base leading-snug font-semibold break-words">{describe(line, t, i18n.language)}</p>
                  {line.reason && <p className="mt-0.5 break-words">{t('employees.history.reasonLine', { reason: line.reason })}</p>}
                  {(line.enteredBy || line.enteredAt) && (
                    <p className="mt-0.5 text-muted-foreground">
                      {t('employees.history.entered', {
                        who: line.enteredBy ?? t('employees.history.someone'),
                        when: line.enteredAt ? `${formatDate(new Date(line.enteredAt), dateFormat)}, ${formatTime(new Date(line.enteredAt), timeFormat)}` : '',
                      })}
                    </p>
                  )}
                </div>
                <p className="flex items-center gap-2 font-medium sm:order-3">
                  {line.upcoming && <Badge variant="warning">{t('employees.history.upcoming')}</Badge>}
                  <span className="whitespace-nowrap">{formatDate(line.date, dateFormat)}</span>
                </p>
              </div>
            </li>
          ))}
        </ol>
      )}
    </SectionCard>
  )
}

function describe(line: HistoryLine, t: TFunction, language: string): string {
  const word = (value?: string) => {
    if (!value) return value
    if (line.kind === 'STATUS') return t(`employees.job.statuses.${value}`)
    // Pay arrives as "INR 780000.00".
    const pay = line.kind === 'PAY_SET' || line.kind === 'PAY_REVISED' ? /^([A-Z]{3}) ([\d.]+)$/.exec(value) : null
    return pay ? money(pay[2], pay[1], language) : value
  }
  const from = word(line.from)
  const to = word(line.to)
  const key = `employees.history.lines.${line.kind}${line.kind === 'PAY_SET' ? (to ? '_amount' : '') : from ? '' : '_first'}`
  return t(key, { from, to })
}
