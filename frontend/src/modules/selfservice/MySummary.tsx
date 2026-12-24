import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useModulesOn } from '../tenancy/useCompanies'
import { useOwnEmployee } from './useOwnEmployee'
import { ChevronRight, Download } from 'lucide-react'
import { Button } from '@/components/ui/button'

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
  const link = 'flex items-center justify-between gap-3 py-2.5 font-medium hover:text-primary'
  const more = <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />
  return (
    <Card className="gap-4 p-5" data-testid="my-summary">
      <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('me.summary.title')}</h2>
      <ul className="divide-y text-sm">
        <li>
          <Link className={link} to="/me/requests">
            <span className="min-w-0 break-words">{t('me.summary.requests', { count: s.openRequests })}</span>
            {more}
          </Link>
        </li>
        {s.unreadAnnouncements > 0 && (
          <li>
            <Link className={link} to="/me/announcements">
              <span className="min-w-0 break-words">{t('me.summary.announcements', { count: s.unreadAnnouncements })}</span>
              {more}
            </Link>
          </li>
        )}
        {s.documentsWaiting > 0 && (
          <li>
            <Link className={link} to="/me/documents">
              <span className="min-w-0 break-words">{t('me.summary.waiting', { count: s.documentsWaiting })}</span>
              {more}
            </Link>
          </li>
        )}
        {s.documentsRejected > 0 && (
          <li>
            <Link className={`${link} text-destructive`} to="/me/documents">
              <span className="min-w-0 break-words">{t('me.summary.rejected', { count: s.documentsRejected })}</span>
              {more}
            </Link>
          </li>
        )}
        {s.expiringDocuments.map((d) => (
          <li key={d.id}>
            <Link className={link} to="/me/documents">
              <span className="min-w-0 break-words">{d.daysLeft < 0 ? t('me.summary.expired', { name: d.name, date: formatDate(d.expiryDate, dateFormat) }) : t('me.summary.expiring', { name: d.name, date: formatDate(d.expiryDate, dateFormat) })}</span>
              {more}
            </Link>
          </li>
        ))}
        {s.recentLetters.map((l) => (
          <li key={l.id}>
            <a className={link} href={`/api/v1/me/letters/${l.id}/file`} download>
              <span className="min-w-0 break-words">{t('me.summary.letter', { kind: t(`letters.kind.${l.kind}`), reference: l.reference })}</span>
              <Download aria-hidden className="size-4 shrink-0 text-muted-foreground" />
            </a>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        <Button asChild variant="outline" size="sm">
          <Link to="/me/profile">{t('nav.myProfile')}</Link>
        </Button>
        {hasLetters && (
          <Button asChild variant="outline" size="sm">
            <Link to="/me/letters">{t('nav.myLetters')}</Link>
          </Button>
        )}
        {hasPolicies && (
          <Button asChild variant="outline" size="sm">
            <Link to="/me/policies">{t('nav.policies')}</Link>
          </Button>
        )}
      </div>
    </Card>
  )
}
