import { useQuery } from '@tanstack/react-query'
import { ChevronRight, Plane, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { PageHeader } from '../../components/PageHeader'
import { formatDate, type DateFormat } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { LeaveAskForm } from './LeaveAskForm'
import { LeaveDetail } from './LeaveDetail'
import { daysText, Refused, refusedText } from './leaveValues'
import { datesText, statusVariant, type Kind, type LeaveView } from './myLeaveValues'
import { useMyKinds, useMyRequests } from './useMyLeave'

type Shows = { what: 'ask' } | { what: 'request'; id: string } | { what: 'change'; id: string } | { what: 'balance'; typeId: string }

/** Me → My leave: my balances on top, then the leave I asked for, the latest first. A line or a balance opens in a sheet. */
export function MyLeavePage() {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const kinds = useMyKinds()
  const requests = useMyRequests()
  const [shows, setShows] = useState<Shows>({ what: 'ask' })
  const [open, setOpen] = useState(false)
  const show = (next: Shows) => {
    setShows(next)
    setOpen(true)
  }
  const close = () => setOpen(false)
  const failed = kinds.error ?? requests.error
  const withBalance = kinds.data?.filter((k) => k.balance) ?? []
  const request = 'id' in shows ? requests.data?.find((r) => r.id === shows.id) : undefined
  const balance = shows.what === 'balance' ? withBalance.find((k) => k.typeId === shows.typeId) : undefined
  const title = balance
    ? t('leave.mine.lines.title', { name: balance.name })
    : shows.what === 'request' && request
      ? request.leaveType
      : t(shows.what === 'change' ? 'leave.mine.change' : 'leave.mine.ask')
  return (
    <div className="flex flex-col gap-5">
      <PageHeader
        title={t('leave.mine.title')}
        description={t('leave.mine.about')}
        action={
          !!kinds.data?.length && (
            <Button onClick={() => show({ what: 'ask' })}>
              <Plus aria-hidden />
              {t('leave.mine.ask')}
            </Button>
          )
        }
      />
      {failed && <p role="alert">{refusedText(t, failed)}</p>}
      {(kinds.isPending || requests.isPending) && !failed && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-64 w-full" />
        </div>
      )}
      {kinds.data?.length === 0 && <EmptyState icon={Plane}>{t('leave.mine.noKinds')}</EmptyState>}
      {withBalance.length > 0 && (
        <section aria-label={t('leave.mine.balances')} className="grid grid-cols-2 gap-3 sm:grid-cols-[repeat(auto-fill,minmax(13rem,1fr))]">
          {withBalance.map((kind) => (
            <BalanceCard key={kind.typeId} kind={kind} format={format} open={() => show({ what: 'balance', typeId: kind.typeId })} />
          ))}
        </section>
      )}
      {requests.data && !!kinds.data && (
        <Card className="gap-0 overflow-hidden py-0">
          <h2 className="border-b px-4 py-3.5 text-[1.0625rem] font-semibold sm:px-5">{t('leave.mine.requests')}</h2>
          {requests.data.length === 0 && <p className="px-4 py-8 text-center text-sm text-muted-foreground sm:px-5">{t('leave.mine.none')}</p>}
          <ul className="divide-y">
            {requests.data.map((r) => (
              <RequestLine key={r.id} request={r} format={format} open={() => show({ what: 'request', id: r.id })} />
            ))}
          </ul>
        </Card>
      )}

      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{title}</SheetTitle>
          </SheetHeader>
          {balance ? (
            <BalanceLines kind={balance} format={format} />
          ) : shows.what === 'request' && request ? (
            <LeaveDetail key={request.id} request={request} change={() => show({ what: 'change', id: request.id })} />
          ) : (
            kinds.data && <LeaveAskForm key={request?.id ?? 'new'} kinds={kinds.data} request={request} close={close} />
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function BalanceCard({ kind, format, open }: { kind: Kind; format: DateFormat; open: () => void }) {
  const { t } = useTranslation()
  const b = kind.balance!
  const notes = [
    b.taken > 0 && t('leave.mine.taken', { days: daysText(t, b.taken) }),
    b.waiting > 0 && t('leave.mine.waiting', { days: daysText(t, b.waiting) }),
    b.toCome > 0 && t('leave.mine.toCome', { days: daysText(t, b.toCome) }),
    kind.usableFrom && t('leave.mine.usableFrom', { date: formatDate(kind.usableFrom, format) }),
  ].filter(Boolean)
  return (
    <button
      type="button"
      onClick={open}
      className="flex min-w-0 flex-col rounded-xl border bg-card px-4 py-3.5 text-start shadow-xs transition-colors outline-none hover:border-primary/40 focus-visible:ring-2 focus-visible:ring-ring"
    >
      <span className="text-sm font-medium break-words">{kind.name}</span>
      <span className="mt-1 font-display text-2xl leading-tight font-bold tracking-tight tabular-nums">
        {b.available} <span className="font-sans text-sm font-normal tracking-normal text-muted-foreground">{t('leave.mine.left')}</span>
      </span>
      {notes.map((note) => (
        <span key={String(note)} className="mt-0.5 text-xs text-muted-foreground">
          {note}
        </span>
      ))}
    </button>
  )
}

function RequestLine({ request: r, format, open }: { request: LeaveView; format: DateFormat; open: () => void }) {
  const { t } = useTranslation()
  const live = r.status === 'WAITING' || r.status === 'SENT_BACK' || r.status === 'APPROVED'
  return (
    <li className="relative flex items-center gap-3 py-3 ps-4 pe-10 text-sm transition-colors hover:bg-accent/40 sm:ps-5">
      <div className="min-w-0 flex-1">
        {/* The button covers the whole line. */}
        <button
          type="button"
          onClick={open}
          className="text-start font-semibold break-words outline-none after:absolute after:inset-0 focus-visible:after:ring-2 focus-visible:after:ring-ring focus-visible:after:ring-inset"
        >
          {r.leaveType}
        </button>
        <p className="text-muted-foreground tabular-nums">
          {datesText(t, r, format)}
          {live && ` · ${daysText(t, r.days)}`}
        </p>
      </div>
      <div className="flex shrink-0 flex-col items-end gap-1">
        <Badge variant={statusVariant[r.status]}>{t(`leave.mine.status.${r.status}`)}</Badge>
        {live && r.documentNeeded && !r.documentGiven && <Badge variant="warning">{t('leave.mine.missing')}</Badge>}
      </div>
      <ChevronRight aria-hidden className="absolute end-4 size-4 text-muted-foreground rtl:rotate-180" />
    </li>
  )
}

/** What the balance is made of, the latest on top. */
function BalanceLines({ kind, format }: { kind: Kind; format: DateFormat }) {
  const { t } = useTranslation()
  const lines = useQuery({
    queryKey: ['me', 'leave', 'lines', kind.typeId],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/me/leave/kinds/{typeId}/lines', { params: { path: { typeId: kind.typeId } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const b = kind.balance!
  return (
    <div className="flex flex-col gap-3 px-5 pb-6 text-sm">
      <p className="-mt-3 text-muted-foreground">{t('leave.mine.yearOf', { from: formatDate(b.yearStart, format), to: formatDate(b.yearEnd, format) })}</p>
      {lines.isPending && <Skeleton className="h-32 w-full" />}
      {lines.isError && <p role="alert">{refusedText(t, lines.error)}</p>}
      {lines.data?.length === 0 && <p className="text-muted-foreground">{t('leave.mine.lines.none')}</p>}
      <ul className="divide-y">
        {lines.data?.map((line, i) => (
          <li key={i} className="flex items-baseline justify-between gap-4 py-2.5">
            <span>
              {t(`leave.mine.lines.${line.kind}`)}
              <span className="block text-muted-foreground tabular-nums">{formatDate(line.date, format)}</span>
            </span>
            <span className={`font-semibold tabular-nums ${line.days < 0 ? 'text-danger' : 'text-success'}`} dir="ltr">
              {line.days > 0 ? '+' : '−'}
              {Math.abs(line.days)}
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}
