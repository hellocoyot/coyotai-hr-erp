import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronRight, CircleCheckBig, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from '../employee/Avatar'
import { RequestDetail } from './RequestDetail'
import { RequestIcon } from './RequestIcon'
import { useInboxCount } from './useInboxCount'
import { approverText, STATUS_STYLE } from './who'
import { Tabs } from '../../components/Tabs'
import { EmptyState } from '../../components/EmptyState'

type Request = components['schemas']['ApprovalRequest']
type Tab = 'inbox' | 'mine' | 'decided'
const SIZE = 20

function NewRequest({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useTranslation()
  const types = useQuery({
    queryKey: ['approvals', 'types'],
    queryFn: async () => (await api.GET('/api/v1/approvals/types')).data ?? [],
  })
  const [type, setType] = useState('')
  const [title, setTitle] = useState('')
  const [summary, setSummary] = useState('')
  const [problem, setProblem] = useState('')
  const queryClient = useQueryClient()
  const send = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/approvals/requests', {
        body: { type: type || types.data?.[0]?.code || '', title, summary },
      })
      if (!response.ok || !data) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
      return data.id
    },
    onSuccess: async (id) => {
      toast.success(t('approvals.sent'))
      await queryClient.invalidateQueries({ queryKey: ['approvals'] })
      onDone(id)
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        if (!title.trim()) {
          setProblem(t('error.check'))
          return
        }
        send.mutate()
      }}
    >
      {(types.data?.length ?? 0) > 1 && (
        <SelectField label={t('approvals.kind')} value={type} onChange={(e) => setType(e.target.value)}>
          {types.data?.map((entry) => (
            <option key={entry.code} value={entry.code}>
              {entry.label}
            </option>
          ))}
        </SelectField>
      )}
      <Field label={t('approvals.titleField')} value={title} maxLength={200} onChange={(e) => setTitle(e.target.value)} />
      <TextareaField label={t('approvals.details')} value={summary} maxLength={2000} onChange={(e) => setSummary(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button busy={send.isPending}>{t('approvals.send')}</Button>
    </form>
  )
}

/** One request in the list. Others' requests show who asked; one's own show what kind it is. */
function Row({ request, tab, onOpen }: { request: Request; tab: Tab; onOpen: () => void }) {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  const date = new Date(request.createdAt)
  return (
    <li>
      <button
        type="button"
        onClick={onOpen}
        className="flex w-full items-start gap-3.5 px-4 py-4 text-start outline-none transition-colors hover:bg-accent/40 focus-visible:bg-accent sm:items-center sm:px-5"
      >
        {tab === 'mine' ? (
          <RequestIcon type={request.type} />
        ) : (
          <Avatar id={request.requesterId} name={request.requesterName} />
        )}
        <span className="flex min-w-0 flex-1 flex-col gap-x-6 gap-y-1.5 sm:flex-row sm:items-center">
          <span className="min-w-0 flex-1">
            <span className="block font-semibold break-words">{request.title}</span>
            <span className="block text-sm break-words text-muted-foreground">
              {tab === 'mine' ? request.typeLabel : `${request.requesterName} · ${request.typeLabel}`}
            </span>
            {request.waitingOn && tab !== 'inbox' && (
              <span className="mt-0.5 block text-sm">{t('approvals.waitingOn', { who: approverText(t, request.waitingOn) })}</span>
            )}
          </span>
          <span className="flex shrink-0 flex-wrap items-center gap-x-3 gap-y-1">
            <time dateTime={request.createdAt} className="text-sm text-muted-foreground tabular-nums">
              {formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, {formatTime(date, settings?.timeFormat ?? 'H12')}
            </time>
            {/* Everything in the inbox is waiting, so only the other lists say how a request stands. */}
            {tab !== 'inbox' && (
              <span className="sm:w-24 sm:text-end">
                <Badge variant={STATUS_STYLE[request.status]}>{t(`approvals.status.${request.status}`)}</Badge>
              </span>
            )}
          </span>
        </span>
        <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground max-sm:mt-3 rtl:rotate-180" />
      </button>
    </li>
  )
}

/** The approvals screen. Under Me → My requests it opens on the "mine" tab and keeps that address. */
export function ApprovalsPage({ base = '/approvals', firstTab = 'inbox' }: { base?: string; firstTab?: Tab }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { id } = useParams()
  const [tab, setTab] = useState<Tab>(firstTab)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const count = useInboxCount().data ?? 0
  const list = useQuery({
    queryKey: ['approvals', 'list', tab, page],
    queryFn: async () => {
      const query = { params: { query: { page, size: SIZE } } }
      const result =
        tab === 'inbox'
          ? await api.GET('/api/v1/approvals/inbox', query)
          : tab === 'mine'
            ? await api.GET('/api/v1/approvals/mine', query)
            : await api.GET('/api/v1/approvals/decided', query)
      if (!result.data) throw new Error('unavailable')
      return result.data
    },
  })
  const pages = Math.max(1, Math.ceil((list.data?.total ?? 0) / SIZE))
  const tabs: Tab[] = ['inbox', 'mine', 'decided']

  return (
    <>
      <PageHeader
        title={t(firstTab === 'mine' ? 'nav.myRequests' : 'approvals.title')}
        description={t('approvals.about')}
        action={
          <PlainButton onClick={() => setCreating(true)}>
            <Plus aria-hidden />
            {t('approvals.new')}
          </PlainButton>
        }
      />
      <Card className="gap-0 overflow-hidden py-0">
        <div className="px-4 pt-1.5 sm:border-b sm:px-3 sm:*:border-b-0">
          <Tabs
            label={t('approvals.title')}
            value={tab}
            onChange={(key) => {
              setTab(key)
              setPage(0)
            }}
            items={tabs.map((key) => ({
              key,
              label: (
                <>
                  {t(`approvals.tab.${key}`)}
                  {key === 'inbox' && count > 0 && <Badge className="rounded-full">{count}</Badge>}
                </>
              ),
            }))}
          />
        </div>
        {list.isPending && (
          <div role="status" aria-label={t('app.loading')} className="p-5">
            <Skeleton className="h-32 w-full" />
          </div>
        )}
        {list.isError && (
          <p role="alert" className="p-5">
            {t('error.unknown')}
          </p>
        )}
        {list.data && list.data.items.length === 0 && (
          <div className="p-5">
            <EmptyState icon={CircleCheckBig}>{t(`approvals.empty.${tab}`)}</EmptyState>
          </div>
        )}
        {list.data && list.data.items.length > 0 && (
          <ul className="divide-y">
            {list.data.items.map((request) => (
              <Row key={request.id} request={request} tab={tab} onOpen={() => navigate(`${base}/${request.id}`)} />
            ))}
          </ul>
        )}
        <Pager page={page} pages={pages} onPage={setPage} />
      </Card>

      <Sheet open={!!id} onOpenChange={(open) => !open && navigate(base)}>
        <SheetContent side="right" className="w-full sm:max-w-lg">
          <SheetHeader>
            <SheetTitle>{t('approvals.request')}</SheetTitle>
            <SheetDescription className="sr-only">{t('approvals.about')}</SheetDescription>
          </SheetHeader>
          {id && <RequestDetail key={id} id={id} />}
        </SheetContent>
      </Sheet>
      <Sheet open={creating} onOpenChange={setCreating}>
        <SheetContent side="right" className="w-full sm:max-w-md">
          <SheetHeader>
            <SheetTitle>{t('approvals.new')}</SheetTitle>
            <SheetDescription>{t('approvals.newAbout')}</SheetDescription>
          </SheetHeader>
          <NewRequest
            onDone={(newId) => {
              setCreating(false)
              setTab('mine')
              setPage(0)
              navigate(`${base}/${newId}`)
            }}
          />
        </SheetContent>
      </Sheet>
    </>
  )
}
