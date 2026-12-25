import { useQuery } from '@tanstack/react-query'
import { ChevronRight, ClipboardList, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useParams } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { EmptyState } from '../../components/EmptyState'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { NewRequestSheet } from './NewRequest'
import { RequestDetail } from './RequestDetail'
import { RequestIcon } from './RequestIcon'
import { approverText, STATUS_STYLE } from './who'

type Request = components['schemas']['ApprovalRequest']
const SIZE = 20

/**
 * Me → My requests: one list of what I sent, the latest on top, with how each one stands. A tap opens a request.
 * Deciding on others' requests is on the Approvals page.
 */
export function MyRequestsPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { id } = useParams()
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const list = useQuery({
    queryKey: ['approvals', 'list', 'mine', page],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/approvals/mine', { params: { query: { page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const items = list.data?.items ?? []
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('nav.myRequests')}
        description={t('approvals.mine.about')}
        action={
          <Button onClick={() => setCreating(true)}>
            <Plus aria-hidden />
            {t('approvals.new')}
          </Button>
        }
      />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-40 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && items.length === 0 && <EmptyState icon={ClipboardList}>{t('approvals.empty.mine')}</EmptyState>}
      {items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul aria-label={t('approvals.mine.list')} className="divide-y">
            {items.map((request) => (
              <Row key={request.id} request={request} onOpen={() => navigate(`/me/requests/${request.id}`)} />
            ))}
          </ul>
          <Pager page={page} pages={Math.max(1, Math.ceil((list.data?.total ?? 0) / SIZE))} onPage={setPage} />
        </Card>
      )}
      <Sheet open={!!id} onOpenChange={(open) => !open && navigate('/me/requests')}>
        <SheetContent side="right" className="w-full sm:max-w-lg">
          <SheetHeader>
            <SheetTitle>{t('approvals.request')}</SheetTitle>
            <SheetDescription className="sr-only">{t('approvals.mine.about')}</SheetDescription>
          </SheetHeader>
          {id && <RequestDetail key={id} id={id} own />}
        </SheetContent>
      </Sheet>
      <NewRequestSheet
        open={creating}
        onOpenChange={setCreating}
        onDone={(newId) => {
          setCreating(false)
          setPage(0)
          navigate(`/me/requests/${newId}`)
        }}
      />
    </div>
  )
}

function Row({ request, onOpen }: { request: Request; onOpen: () => void }) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const sent = t('approvals.mine.sentOn', { date: formatDate(new Date(request.createdAt), dateFormat) })
  return (
    <li>
      <button type="button" onClick={onOpen} className="flex w-full items-center gap-4 px-4 py-4 text-start outline-none transition-colors hover:bg-accent/40 focus-visible:bg-accent sm:px-5">
        <RequestIcon type={request.type} />
        <span className="flex min-w-0 flex-1 flex-col items-start gap-x-6 gap-y-2 sm:flex-row sm:items-center">
          <span className="min-w-0 flex-1">
            <span className="block font-semibold break-words">{request.title}</span>
            <span className="block text-sm break-words text-muted-foreground tabular-nums">
              {request.waitingOn ? `${sent} · ${t('approvals.waitingOn', { who: approverText(t, request.waitingOn) })}` : sent}
            </span>
          </span>
          <Badge variant={STATUS_STYLE[request.status]}>{t(`approvals.status.${request.status}`)}</Badge>
        </span>
        <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />
      </button>
    </li>
  )
}
