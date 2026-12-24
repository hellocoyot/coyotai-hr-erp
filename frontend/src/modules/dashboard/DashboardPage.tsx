import { useQuery } from '@tanstack/react-query'
import { Building2, ChevronRight, CircleCheck, FileClock, type LucideIcon, Network, UserCheck, UsersRound } from 'lucide-react'
import { type ReactNode, useId, useState } from 'react'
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
import { barPercent, type DashboardBar, filterQuery, LIST_GROUPS } from './dashboardValues'

/** How many people are in each group: name, bar and number on one line, the longest bar being the largest group. */
function Bars({ title, icon: Icon, bars }: { title: string; icon: LucideIcon; bars: DashboardBar[] }) {
  const { t } = useTranslation()
  const most = Math.max(0, ...bars.map((b) => b.count))
  return (
    <Card className="gap-0 py-0">
      <h3 className="flex items-center gap-2.5 border-b px-5 py-4 font-display text-[1.0625rem] leading-snug font-semibold">
        <Icon aria-hidden className="size-[1.125rem] shrink-0 text-primary" />
        {title}
      </h3>
      {bars.length === 0 && <p className="px-5 py-4 text-sm text-muted-foreground">{t('dashboard.nobody')}</p>}
      <ul className="flex flex-col gap-3.5 px-5 py-5 empty:hidden">
        {bars.map((b) => (
          <li key={b.id} className="grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)_2rem] items-center gap-3 text-sm">
            <span className="break-words">{b.name}</span>
            <span aria-hidden className="h-2.5 rounded-e-sm bg-secondary">
              <span className="block h-full rounded-e-sm bg-primary" style={{ width: `${barPercent(b.count, most)}%` }} />
            </span>
            <span className="text-end font-semibold tabular-nums">{b.count}</span>
          </li>
        ))}
      </ul>
    </Card>
  )
}

/** A part of the dashboard under its own heading, with its boxes side by side where there is room. */
function Section({ title, className, children }: { title: string; className: string; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="text-lg font-semibold">
        {title}
      </h2>
      <div className={`grid gap-3 sm:gap-4 ${className}`}>{children}</div>
    </section>
  )
}

/** One headline number; with an address the whole box opens that page, and it stands out while something waits. */
function NumberCard({ label, value, icon: Icon, testId, to }: { label: string; value: number; icon: LucideIcon; testId: string; to?: string }) {
  const title = <h2 className="font-sans text-sm leading-snug font-medium text-muted-foreground">{label}</h2>
  return (
    <Card className={`relative justify-between gap-4 p-4 sm:p-5 ${to ? 'transition-colors hover:border-primary/40 hover:bg-accent/40' : ''}`} data-testid={testId}>
      <div className="flex items-start justify-between gap-3">
        {to ? (
          <Link className="after:absolute after:inset-0 after:rounded-xl" to={to}>
            {title}
          </Link>
        ) : (
          title
        )}
        <span aria-hidden className={`grid size-9 shrink-0 place-items-center rounded-lg max-sm:hidden ${to && value > 0 ? 'bg-warning-soft text-warning' : 'bg-accent text-accent-foreground'}`}>
          <Icon className="size-[1.125rem]" />
        </span>
      </div>
      <p className="flex items-end justify-between font-display text-4xl leading-none font-bold tracking-tight">
        {value}
        {to && <ChevronRight aria-hidden className="size-5 text-muted-foreground rtl:rotate-180" />}
      </p>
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
  return (
    <div className="flex flex-col gap-7">
      <PageHeader
        title={t('dashboard.title')}
        description={t('dashboard.about')}
        action={
          choices.data && (
            <div className="grid w-full grid-cols-2 gap-3 sm:w-[26rem]">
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
          )
        }
      />
      {dashboard.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {dashboard.isError && <p role="alert">{t('error.unknown')}</p>}
      {d && (
        <>
          <div className={`grid grid-cols-2 gap-3 sm:gap-4 ${d.pendingDocuments == null ? 'lg:grid-cols-3 max-lg:*:last:col-span-2' : 'xl:grid-cols-4'}`}>
            <NumberCard label={t('dashboard.total')} value={d.total} icon={UsersRound} testId="card-total" />
            <NumberCard label={t('dashboard.active')} value={d.active} icon={UserCheck} testId="card-active" />
            <NumberCard label={t('dashboard.pendingApprovals')} value={d.pendingApprovals} icon={CircleCheck} testId="card-pendingApprovals" to="/approvals" />
            {d.pendingDocuments != null && (
              <NumberCard
                label={t('dashboard.pendingDocuments')}
                value={d.pendingDocuments}
                icon={FileClock}
                testId="card-pendingDocuments"
                to={hasReports ? '/reports/pending-documents' : undefined}
              />
            )}
          </div>
          {LIST_GROUPS.map((group) => (
            <Section key={group.key} title={t(`dashboard.group.${group.key}`)} className="md:grid-cols-3">
              {group.widgets.map((w) => (
                <ListCard key={w} widget={w} data={d[w]} dateFormat={dateFormat} />
              ))}
            </Section>
          ))}
          <Section title={t('dashboard.group.strength')} className="md:grid-cols-2">
            <Bars title={t('dashboard.byDepartment')} icon={Network} bars={d.byDepartment} />
            <Bars title={t('dashboard.byBranch')} icon={Building2} bars={d.byBranch} />
          </Section>
        </>
      )}
    </div>
  )
}
