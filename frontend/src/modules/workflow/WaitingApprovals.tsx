import { useQuery } from '@tanstack/react-query'
import { CircleCheckBig } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { IconLine } from '../../components/IconLine'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useCompanies } from '../tenancy/useCompanies'

/** How many requests show before "See all". */
const FIRST = 5

/** On Home: the requests waiting for the signed-in person's decision. Not shown while nothing waits. */
export function WaitingApprovals() {
  const { t } = useTranslation()
  const active = useCompanies().data?.activeId
  const settings = useCompanySettings().data
  const inbox = useQuery({
    queryKey: ['approvals', 'list', 'home'],
    enabled: !!active,
    refetchInterval: 30_000,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/approvals/inbox', { params: { query: { page: 0, size: FIRST } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const total = inbox.data?.total ?? 0
  if (!inbox.isError && total === 0) return null
  const when = (at: string) => {
    const date = new Date(at)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }
  return (
    <Card className="gap-0 overflow-hidden py-0" data-testid="waiting-approvals">
      <h2 className="flex items-center gap-2.5 border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">
        {t('approvals.home.title')}{' '}
        {total > 0 && <Badge className="rounded-full bg-highlight font-sans text-highlight-foreground">{total}</Badge>}
      </h2>
      {inbox.data ? (
        <ul className="divide-y text-sm">
          {inbox.data.items.map((request) => (
            <IconLine
              key={request.id}
              icon={CircleCheckBig}
              tone="new"
              to={`/approvals/${request.id}`}
              detail={[request.typeLabel, request.requesterName, when(request.createdAt)].join(' · ')}
            >
              {request.title}
            </IconLine>
          ))}
        </ul>
      ) : (
        <p role="alert" className="m-5">
          {t('error.unknown')}
        </p>
      )}
      {total > FIRST && (
        <div className="border-t px-2 py-1.5">
          <Button asChild variant="ghost" size="sm">
            <Link to="/approvals">{t('approvals.home.all', { count: total })}</Link>
          </Button>
        </div>
      )}
    </Card>
  )
}
