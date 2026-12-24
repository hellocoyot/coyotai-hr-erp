import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { useCompanySettings } from '../company/useCompanySettings'
import { useModulesOn } from '../tenancy/useCompanies'
import { useJobChoices } from '../employee/useJobChoices'
import { ListCard } from './ListCard'
import { barPercent, type DashboardBar, filterQuery, LIST_WIDGETS } from './dashboardValues'

function Bars({ title, bars }: { title: string; bars: DashboardBar[] }) {
  const { t } = useTranslation()
  const most = Math.max(0, ...bars.map((b) => b.count))
  return (
    <Card className="gap-3 p-4 max-sm:col-span-2 sm:p-5">
      <h2 className="font-sans text-sm font-medium text-muted-foreground">{title}</h2>
      {bars.length === 0 && <p className="text-sm text-muted-foreground">{t('dashboard.nobody')}</p>}
      <ul className="flex flex-col gap-3">
        {bars.map((b) => (
          <li key={b.id} className="text-sm">
            <div className="flex justify-between gap-3">
              <span className="break-words">{b.name}</span>
              <span className="font-semibold tabular-nums">{b.count}</span>
            </div>
            <div className="mt-1.5 h-2 rounded-full bg-secondary">
              <div className="h-2 rounded-full bg-primary" style={{ width: `${barPercent(b.count, most)}%` }} />
            </div>
          </li>
        ))}
      </ul>
    </Card>
  )
}

/** The HR dashboard: live numbers about the people the signed-in person may see. */
export function DashboardPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const choices = useJobChoices()
  const hasReports = useModulesOn('reports')
  const [legalEntityId, setLegalEntityId] = useState('')
  const [branchId, setBranchId] = useState('')
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const dashboard = useQuery({
    queryKey: ['dashboard', 'hr', legalEntityId, branchId],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/dashboard/hr', { params: { query: filterQuery(legalEntityId, branchId) } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const d = dashboard.data
  const number = (label: string, value: number, testId: string, to?: string) => {
    const body = (
      <>
        <h2 className="font-sans text-sm font-medium text-muted-foreground">{label}</h2>
        <p className="mt-1 font-display text-4xl font-bold tracking-tight tabular-nums">{value}</p>
      </>
    )
    return (
      <Card className={`relative gap-1 p-4 sm:p-5 ${to ? 'transition-colors hover:border-primary/40 hover:bg-accent/40' : ''}`} data-testid={testId}>
        {to ? (
          <Link className="after:absolute after:inset-0" to={to}>
            {body}
          </Link>
        ) : (
          body
        )}
      </Card>
    )
  }
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('dashboard.title')} description={t('dashboard.about')} />
      {choices.data && (
        <div className="grid max-w-2xl gap-3 sm:grid-cols-2">
          <SelectField label={t('dashboard.legalEntity')} value={legalEntityId} onChange={(e) => setLegalEntityId(e.target.value)}>
            <option value="">{t('dashboard.all')}</option>
            {choices.data.legalEntities.filter((x) => x.active).map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </SelectField>
          <SelectField label={t('dashboard.branch')} value={branchId} onChange={(e) => setBranchId(e.target.value)}>
            <option value="">{t('dashboard.all')}</option>
            {choices.data.branches.filter((x) => x.active).map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </SelectField>
        </div>
      )}
      {dashboard.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {dashboard.isError && <p role="alert">{t('error.unknown')}</p>}
      {d && (
        <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-3">
          {number(t('dashboard.total'), d.total, 'card-total')}
          {number(t('dashboard.active'), d.active, 'card-active')}
          {LIST_WIDGETS.map((w) => (
            <ListCard key={w} widget={w} data={d[w]} dateFormat={dateFormat} />
          ))}
          {number(t('dashboard.pendingApprovals'), d.pendingApprovals, 'card-pendingApprovals', '/approvals')}
          {d.pendingDocuments != null && number(t('dashboard.pendingDocuments'), d.pendingDocuments, 'card-pendingDocuments', hasReports ? '/reports/pending-documents' : undefined)}
          <Bars title={t('dashboard.byDepartment')} bars={d.byDepartment} />
          <Bars title={t('dashboard.byBranch')} bars={d.byBranch} />
        </div>
      )}
    </div>
  )
}
