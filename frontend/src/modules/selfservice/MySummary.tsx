import { useQuery } from '@tanstack/react-query'
import { AlarmClockPlus, BookOpen, CalendarCheck, CalendarClock, CalendarDays, ClipboardList, FileCheck, FileClock, FileX, FolderOpen, LogIn, Megaphone, Plane, UserRound, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { meets, screenNeeds } from '../../app/moduleNeeds'
import { IconLine } from '../../components/IconLine'
import { kindText, planOf } from '../attendance/extraWork'
import { useMyExtraWork } from '../attendance/useMyExtraWork'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useCompanies, useModulesOn } from '../tenancy/useCompanies'
import { useOwnEmployee } from './useOwnEmployee'

/** Shortcuts to the person's own pages, with the ones of every day first. Each shows under the same rule as its menu entry. */
const PAGES: { to: string; label: string; icon: LucideIcon }[] = [
  { to: '/me/punch', label: 'nav.myPunch', icon: LogIn },
  { to: '/me/attendance', label: 'nav.myAttendance', icon: CalendarCheck },
  { to: '/me/leave', label: 'nav.myLeave', icon: Plane },
  { to: '/me/time', label: 'nav.myTime', icon: CalendarDays },
  { to: '/me/profile', label: 'nav.myProfile', icon: UserRound },
  { to: '/me/documents', label: 'nav.myDocuments', icon: FolderOpen },
  { to: '/me/letters', label: 'nav.myLetters', icon: FileCheck },
  { to: '/me/policies', label: 'nav.policies', icon: BookOpen },
  { to: '/me/announcements', label: 'nav.announcements', icon: Megaphone },
  { to: '/me/requests', label: 'nav.myRequests', icon: ClipboardList },
]

/**
 * The short summary on an employee's home page, with what needs them first. Not shown to someone without an employee record.
 * Extra work that waits for an answer shows without self-service too: the hours do not count until it is accepted.
 */
export function MySummary() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const own = useOwnEmployee()
  const selfService = useModulesOn('self_service')
  const modules = useCompanies().data?.modules ?? []
  const extraWork = useMyExtraWork(!!own.data && meets(screenNeeds['/me/extra-work'], modules))
  const summary = useQuery({
    queryKey: ['me', 'summary'],
    enabled: !!own.data && selfService,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/me/summary')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (!own.data || (selfService && summary.isPending)) return null
  const s = selfService ? summary.data : undefined
  // The list has the latest first; here the next one to come stands on top.
  const waiting = (extraWork.data ?? []).filter((w) => w.status === 'WAITING').reverse()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
    <>
      {(s || waiting.length > 0) && (
        <Card className="gap-0 overflow-hidden py-0" data-testid="my-summary">
          <h2 className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">{t('me.summary.title')}</h2>
          <ul className="divide-y text-sm">
            {waiting.map((w) => (
              <IconLine
                key={w.id}
                icon={AlarmClockPlus}
                tone="new"
                to={`/me/extra-work?open=${w.id}`}
                detail={`${kindText(t, w)}, ${planOf(t, w, dateFormat, settings.data?.timeFormat ?? 'H24')}`}
              >
                {t('me.summary.extraWork')}
              </IconLine>
            ))}
            {s && (
              <>
                {s.documentsRejected > 0 && (
                  <IconLine icon={FileX} tone="danger" to="/me/documents">
                    {t('me.summary.rejected', { count: s.documentsRejected })}
                  </IconLine>
                )}
                {s.expiringDocuments.map((d) => (
                  <IconLine key={d.id} icon={CalendarClock} tone={d.daysLeft < 0 ? 'danger' : 'warning'} to="/me/documents">
                    {t(d.daysLeft < 0 ? 'me.summary.expired' : 'me.summary.expiring', { name: d.name, date: formatDate(d.expiryDate, dateFormat) })}
                  </IconLine>
                ))}
                {s.unreadAnnouncements > 0 && (
                  <IconLine icon={Megaphone} tone="new" to="/me/announcements">
                    {t('me.summary.announcements', { count: s.unreadAnnouncements })}
                  </IconLine>
                )}
                <IconLine icon={ClipboardList} to="/me/requests">
                  {t('me.summary.requests', { count: s.openRequests })}
                </IconLine>
                {s.documentsWaiting > 0 && (
                  <IconLine icon={FileClock} to="/me/documents">
                    {t('me.summary.waiting', { count: s.documentsWaiting })}
                  </IconLine>
                )}
                {s.recentLetters.map((l) => (
                  <IconLine key={l.id} icon={FileCheck} file={`/api/v1/me/letters/${l.id}/file`}>
                    {t('me.summary.letter', { kind: t(`letters.kind.${l.kind}`), reference: l.reference })}
                  </IconLine>
                ))}
              </>
            )}
          </ul>
        </Card>
      )}
      <nav aria-labelledby="home-pages">
        <h2 id="home-pages" className="mb-3 text-[1.0625rem] leading-snug font-semibold">
          {t('me.summary.pages')}
        </h2>
        <ul className="grid grid-cols-2 gap-3 sm:grid-cols-3">
          {PAGES.filter((page) => meets(screenNeeds[page.to], modules)).map((page) => (
            <li key={page.to}>
              <Link
                to={page.to}
                className="flex h-full flex-col gap-3 rounded-xl border bg-card p-4 text-sm font-semibold transition-colors hover:border-primary/40 hover:bg-accent/40"
              >
                <page.icon aria-hidden className="size-5 text-primary" />
                {t(page.label)}
              </Link>
            </li>
          ))}
        </ul>
      </nav>
    </>
  )
}
