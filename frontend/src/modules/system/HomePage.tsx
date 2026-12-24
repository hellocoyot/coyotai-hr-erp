import { useQuery } from '@tanstack/react-query'
import { LayoutDashboard } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { Banner } from '../../components/Banner'
import { bannerTitle, onBanner } from '../../components/bannerStyles'
import { formatDate, formatTime } from '../company/format'
import { SetupChecklist } from '../company/SetupChecklist'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from '../employee/Avatar'
import { MySummary } from '../selfservice/MySummary'
import { useOwnEmployee } from '../selfservice/useOwnEmployee'
import { useCan, useModulesOn } from '../tenancy/useCompanies'
import { WaitingApprovals } from '../workflow/WaitingApprovals'

/** How many sign-ins show before "Show all". */
const FIRST = 5

export function HomePage({ name, email }: { name: string; email: string }) {
  const { t } = useTranslation()
  const mayView = useCan('employee.view')
  const canSeeDashboard = useModulesOn('dashboard') && mayView
  const own = useOwnEmployee().data

  return (
    <>
      <Banner
        picture={<Avatar id={own?.id ?? ''} name={name} photoFileId={own?.photoFileId} size="lg" />}
        title={<h1 className={bannerTitle}>{t('home.welcome', { name })}</h1>}
        action={
          canSeeDashboard && (
            <Button asChild variant="outline" className={onBanner.button}>
              <Link to="/people/dashboard">
                <LayoutDashboard aria-hidden />
                {t('dashboard.open')}
              </Link>
            </Button>
          )
        }
      >
        {email}
      </Banner>
      {/* With nothing to show on the left, the sign-ins take the whole width. */}
      <div className="flex flex-col gap-6 xl:flex-row xl:items-start">
        <div className="flex min-w-0 flex-col gap-6 empty:hidden xl:flex-[999_1_0]">
          <WaitingApprovals />
          <SetupChecklist />
          <MySummary />
        </div>
        <div className="min-w-0 xl:flex-[1_1_23rem]">
          <SignIns />
        </div>
      </div>
    </>
  )
}

/** The person's own latest sign-ins, so a strange one is noticed. */
function SignIns() {
  const { t } = useTranslation()
  const [all, setAll] = useState(false)
  const signIns = useQuery({
    queryKey: ['sign-ins'],
    queryFn: async () => (await api.GET('/api/v1/auth/me/sign-ins')).data ?? [],
  })
  const settings = useCompanySettings().data
  const entries = signIns.data ?? []
  return (
    <Card className="gap-0 overflow-hidden py-0">
      <h2 className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">{t('home.recent')}</h2>
      <ul className="divide-y text-sm">
        {(all ? entries : entries.slice(0, FIRST)).map((entry) => {
          const at = new Date(entry.at)
          const ok = entry.outcome === 'SUCCESS'
          return (
            <li key={entry.at} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-0.5 px-5 py-3">
              <span className={`flex items-center gap-2.5 font-medium ${ok ? '' : 'text-danger'}`}>
                <span aria-hidden className={`size-2 shrink-0 rounded-full ${ok ? 'bg-success' : 'bg-danger'}`} />
                {t(`home.outcome.${entry.outcome}`)}
              </span>
              <time dateTime={entry.at} className="shrink-0 text-end text-muted-foreground tabular-nums">
                {`${formatDate(at, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(at, settings?.timeFormat ?? 'H12')}`}
              </time>
            </li>
          )
        })}
      </ul>
      {!all && entries.length > FIRST && (
        <div className="border-t px-2 py-1.5">
          <Button variant="ghost" size="sm" onClick={() => setAll(true)}>
            {t('dashboard.showAll', { count: entries.length })}
          </Button>
        </div>
      )}
    </Card>
  )
}
