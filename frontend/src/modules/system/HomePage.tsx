import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { SetupChecklist } from '../company/SetupChecklist'
import { useCan, useModulesOn } from '../tenancy/useCompanies'
import { MySummary } from '../selfservice/MySummary'

export function HomePage({ name, email }: { name: string; email: string }) {
  const { t, i18n } = useTranslation()
  const signIns = useQuery({
    queryKey: ['sign-ins'],
    queryFn: async () => (await api.GET('/api/v1/auth/me/sign-ins')).data ?? [],
  })
  const mayView = useCan('employee.view')
  const canSeeDashboard = useModulesOn('dashboard') && mayView
  const when = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' })

  return (
    <>
      <PageHeader title={t('home.welcome', { name })} description={email} />
      <SetupChecklist />
      {canSeeDashboard && (
        <p className="text-sm">
          <Link className="underline-offset-2 hover:underline" to="/people/dashboard">
            {t('dashboard.open')}
          </Link>
        </p>
      )}
      <MySummary />
      <Card className="max-w-xl gap-2 p-5">
        <h2 className="font-semibold">{t('home.recent')}</h2>
        <ul className="divide-y text-sm">
          {signIns.data?.map((entry) => (
            <li key={entry.at} className="flex justify-between gap-3 py-2">
              <span>{t(`home.outcome.${entry.outcome}`)}</span>
              <time dateTime={entry.at} className="text-muted-foreground">
                {when.format(new Date(entry.at))}
              </time>
            </li>
          ))}
        </ul>
      </Card>
    </>
  )
}
