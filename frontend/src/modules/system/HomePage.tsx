import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { SetupChecklist } from '../company/SetupChecklist'
import { useCan, useModulesOn } from '../tenancy/useCompanies'
import { MySummary } from '../selfservice/MySummary'
import { LayoutDashboard } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'

export function HomePage({ name, email }: { name: string; email: string }) {
  const { t } = useTranslation()
  const signIns = useQuery({
    queryKey: ['sign-ins'],
    queryFn: async () => (await api.GET('/api/v1/auth/me/sign-ins')).data ?? [],
  })
  const mayView = useCan('employee.view')
  const canSeeDashboard = useModulesOn('dashboard') && mayView
  const settings = useCompanySettings().data
  const when = (at: string) => {
    const date = new Date(at)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }

  return (
    <>
      <PageHeader
        title={t('home.welcome', { name })}
        description={email}
        action={
          canSeeDashboard && (
            <Button asChild variant="outline">
              <Link to="/people/dashboard">
                <LayoutDashboard aria-hidden />
                {t('dashboard.open')}
              </Link>
            </Button>
          )
        }
      />
      <div className="grid items-start gap-6 lg:grid-cols-2">
        <SetupChecklist />
        <MySummary />
        <Card className="gap-2 p-5">
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('home.recent')}</h2>
          <ul className="divide-y text-sm">
            {signIns.data?.map((entry) => (
              <li key={entry.at} className="flex items-center justify-between gap-3 py-2.5">
                <span className="flex items-center gap-2.5">
                  <span aria-hidden className={`size-2 shrink-0 rounded-full ${entry.outcome === 'SUCCESS' ? 'bg-success' : 'bg-danger'}`} />
                  {t(`home.outcome.${entry.outcome}`)}
                </span>
                <time dateTime={entry.at} className="text-end text-muted-foreground tabular-nums">
                  {when(entry.at)}
                </time>
              </li>
            ))}
          </ul>
        </Card>
      </div>
    </>
  )
}
