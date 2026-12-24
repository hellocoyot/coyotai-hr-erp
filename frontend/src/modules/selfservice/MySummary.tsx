import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useModulesOn } from '../tenancy/useCompanies'
import { useOwnEmployee } from './useOwnEmployee'

/** The short summary on an employee's home page. Not shown to someone without an employee record. */
export function MySummary() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const own = useOwnEmployee()
  const selfService = useModulesOn('self_service')
  const hasLetters = useModulesOn('letters')
  const hasPolicies = useModulesOn('policies')
  const summary = useQuery({
    queryKey: ['me', 'summary'],
    enabled: !!own.data && selfService,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/me/summary')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (!selfService || !own.data || !summary.data) return null
  const s = summary.data
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const link = 'underline-offset-2 hover:underline'
  return (
    <Card className="max-w-xl gap-3 p-5" data-testid="my-summary">
      <h2 className="font-semibold">{t('me.summary.title')}</h2>
      <ul className="flex flex-col gap-2 text-sm">
        <li>
          <Link className={link} to="/me/requests">
            {t('me.summary.requests', { count: s.openRequests })}
          </Link>
        </li>
        {s.unreadAnnouncements > 0 && (
          <li>
            <Link className={link} to="/me/announcements">
              {t('me.summary.announcements', { count: s.unreadAnnouncements })}
            </Link>
          </li>
        )}
        {s.documentsWaiting > 0 && (
          <li>
            <Link className={link} to="/me/documents">
              {t('me.summary.waiting', { count: s.documentsWaiting })}
            </Link>
          </li>
        )}
        {s.documentsRejected > 0 && (
          <li>
            <Link className={`${link} text-destructive`} to="/me/documents">
              {t('me.summary.rejected', { count: s.documentsRejected })}
            </Link>
          </li>
        )}
        {s.expiringDocuments.map((d) => (
          <li key={d.id}>
            <Link className={link} to="/me/documents">
              {d.daysLeft < 0 ? t('me.summary.expired', { name: d.name, date: formatDate(d.expiryDate, dateFormat) }) : t('me.summary.expiring', { name: d.name, date: formatDate(d.expiryDate, dateFormat) })}
            </Link>
          </li>
        ))}
        {s.recentLetters.map((l) => (
          <li key={l.id}>
            <a className={link} href={`/api/v1/me/letters/${l.id}/file`} download>
              {t('me.summary.letter', { kind: t(`letters.kind.${l.kind}`), reference: l.reference })}
            </a>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-x-4 gap-y-1 text-sm text-muted-foreground">
        <Link className={link} to="/me/profile">
          {t('nav.myProfile')}
        </Link>
        {hasLetters && (
          <Link className={link} to="/me/letters">
            {t('nav.myLetters')}
          </Link>
        )}
        {hasPolicies && (
          <Link className={link} to="/me/policies">
            {t('nav.policies')}
          </Link>
        )}
      </div>
    </Card>
  )
}
