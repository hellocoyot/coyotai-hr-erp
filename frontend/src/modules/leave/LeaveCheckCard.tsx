import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PersonSearch } from '../attendance/PersonSearch'
import { type DateFormat, formatDate } from '../company/format'
import { daysText, isPeriodic, Refused, refusedText } from './leaveValues'

/** Pick a person and see their policy and the days it gives them this leave year. Nothing is saved. */
export function LeaveCheckCard({ dateFormat }: { dateFormat: DateFormat }) {
  const { t } = useTranslation()
  const [person, setPerson] = useState({ id: '', label: '' })
  const check = useQuery({
    queryKey: ['leave', 'check', person.id],
    enabled: !!person.id,
    retry: false,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/leave-policies/check/{employeeId}', { params: { path: { employeeId: person.id } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  return (
    <Card className="gap-4 p-5">
      <div>
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('leave.check.title')}</h2>
        <p className="text-sm text-muted-foreground">{t('leave.check.about')}</p>
      </div>
      <PersonSearch label={t('leave.check.person')} value={person.id} valueLabel={person.label} onChange={(id, label) => setPerson({ id, label })} />
      {check.isLoading && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-16 w-full" />
        </div>
      )}
      {check.isError && (
        <p role="alert" className="text-sm text-destructive">
          {refusedText(t, check.error)}
        </p>
      )}
      {check.data && (
        <div className="flex flex-col gap-3" aria-live="polite">
          <p className="text-sm">
            {check.data.policyName ? t('leave.check.policy', { name: check.data.policyName }) : t('leave.check.noPolicy')}
            <span className="block text-muted-foreground">{t('leave.year.running', { from: formatDate(check.data.yearStart, dateFormat), to: formatDate(check.data.yearEnd, dateFormat) })}</span>
          </p>
          <ul className="divide-y rounded-lg border">
            {check.data.lines.map((line) => (
              <li key={line.leaveType} className="flex flex-col gap-1 px-3 py-2 text-sm">
                <span className="flex flex-wrap justify-between gap-2">
                  <span className="font-medium">{line.leaveType}</span>
                  <span className="tabular-nums">{t(`leave.check.${isPeriodic(line.credit) ? 'year' : line.credit}`, { days: daysText(t, line.days) })}</span>
                </span>
                <span className="text-muted-foreground">
                  {isPeriodic(line.credit) && `${t('leave.check.soFar', { days: daysText(t, line.daysSoFar) })} · `}
                  {t('leave.check.usable', { date: formatDate(line.usableFrom, dateFormat) })}
                </span>
                {line.credits.length > 0 && (
                  <details className="text-muted-foreground">
                    <summary className="cursor-pointer">{t('leave.check.when')}</summary>
                    <ul className="ps-4 pt-1">
                      {line.credits.map((c) => (
                        <li key={c.date} className="tabular-nums">
                          {formatDate(c.date, dateFormat)}: {daysText(t, c.days)}
                        </li>
                      ))}
                    </ul>
                  </details>
                )}
              </li>
            ))}
            <li className="px-3 py-2 text-sm text-muted-foreground">{t('leave.check.lossOfPay')}</li>
          </ul>
        </div>
      )}
    </Card>
  )
}
