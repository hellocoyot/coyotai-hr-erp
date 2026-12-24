import { useQuery } from '@tanstack/react-query'
import { BookOpen, CalendarClock, ChevronRight, ClipboardList, Download, FileCheck, FileClock, FileX, FolderOpen, Megaphone, UserRound, type LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { meets, screenNeeds } from '../../app/moduleNeeds'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useCompanies, useModulesOn } from '../tenancy/useCompanies'
import { useOwnEmployee } from './useOwnEmployee'

/** The self-service pages, in the order of the menu. */
const PAGES: { to: string; label: string; icon: LucideIcon }[] = [
  { to: '/me/profile', label: 'nav.myProfile', icon: UserRound },
  { to: '/me/documents', label: 'nav.myDocuments', icon: FolderOpen },
  { to: '/me/letters', label: 'nav.myLetters', icon: FileCheck },
  { to: '/me/policies', label: 'nav.policies', icon: BookOpen },
  { to: '/me/announcements', label: 'nav.announcements', icon: Megaphone },
  { to: '/me/requests', label: 'nav.myRequests', icon: ClipboardList },
]

const TONES = {
  plain: 'bg-accent text-accent-foreground',
  new: 'bg-highlight text-highlight-foreground',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
}

function Line({ icon: Icon, tone = 'plain', to, file, children }: { icon: LucideIcon; tone?: keyof typeof TONES; to?: string; file?: string; children: ReactNode }) {
  const look = 'flex items-center gap-3.5 px-5 py-3 font-medium transition-colors hover:bg-accent/50'
  const inside = (
    <>
      <span aria-hidden className={`grid size-9 shrink-0 place-items-center rounded-lg ${TONES[tone]}`}>
        <Icon className="size-[1.125rem]" />
      </span>
      <span className="min-w-0 flex-1 break-words">{children}</span>
      {file ? <Download aria-hidden className="size-4 shrink-0 text-muted-foreground" /> : <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />}
    </>
  )
  return (
    <li>
      {file ? (
        <a className={look} href={file} download>
          {inside}
        </a>
      ) : (
        <Link className={look} to={to ?? '/'}>
          {inside}
        </Link>
      )}
    </li>
  )
}

/** The short summary on an employee's home page, with what needs them first. Not shown to someone without an employee record. */
export function MySummary() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const own = useOwnEmployee()
  const selfService = useModulesOn('self_service')
  const modules = useCompanies().data?.modules ?? []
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
  return (
    <>
      <Card className="gap-0 overflow-hidden py-0" data-testid="my-summary">
        <h2 className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">{t('me.summary.title')}</h2>
        <ul className="divide-y text-sm">
          {s.documentsRejected > 0 && (
            <Line icon={FileX} tone="danger" to="/me/documents">
              {t('me.summary.rejected', { count: s.documentsRejected })}
            </Line>
          )}
          {s.expiringDocuments.map((d) => (
            <Line key={d.id} icon={CalendarClock} tone={d.daysLeft < 0 ? 'danger' : 'warning'} to="/me/documents">
              {t(d.daysLeft < 0 ? 'me.summary.expired' : 'me.summary.expiring', { name: d.name, date: formatDate(d.expiryDate, dateFormat) })}
            </Line>
          ))}
          {s.unreadAnnouncements > 0 && (
            <Line icon={Megaphone} tone="new" to="/me/announcements">
              {t('me.summary.announcements', { count: s.unreadAnnouncements })}
            </Line>
          )}
          <Line icon={ClipboardList} to="/me/requests">
            {t('me.summary.requests', { count: s.openRequests })}
          </Line>
          {s.documentsWaiting > 0 && (
            <Line icon={FileClock} to="/me/documents">
              {t('me.summary.waiting', { count: s.documentsWaiting })}
            </Line>
          )}
          {s.recentLetters.map((l) => (
            <Line key={l.id} icon={FileCheck} file={`/api/v1/me/letters/${l.id}/file`}>
              {t('me.summary.letter', { kind: t(`letters.kind.${l.kind}`), reference: l.reference })}
            </Line>
          ))}
        </ul>
      </Card>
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
