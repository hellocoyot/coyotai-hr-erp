import { useQuery } from '@tanstack/react-query'
import { CalendarDays, Plane, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { Pager } from '../../components/Pager'
import { SectionCard } from '../../components/SectionCard'
import { useCompanySettings } from '../company/useCompanySettings'
import { BalanceCard, BalanceLines } from './Balance'
import { AdjustForm, CaseForm, CompOffForm, OpeningForm, PayoutForm } from './BalanceForms'
import { EnterLeaveForm } from './EnterLeaveForm'
import { Refused, refusedText } from './leaveValues'
import { OptionalHolidaysCard } from './OptionalHolidaysCard'
import type { HrKind } from './myLeaveValues'
import { TeamLeaveDetail } from './TeamLeaveDetail'
import { TeamLeaveLines } from './TeamLeaveLines'
import { useEmployeeLeave } from './useTeamLeave'
import { YearEndNote } from './YearEnd'

const PAGE = 25
type Shows = { what: 'enter' } | { what: 'request'; id: string } | { what: 'balance'; typeId: string }

/** The Leave tab of an employee: balances on top, then the leave, the latest first. A card or a line opens in a sheet. */
export function EmployeeLeaveTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const leave = useEmployeeLeave(employeeId)
  const [page, setPage] = useState(0)
  const [shows, setShows] = useState<Shows>({ what: 'enter' })
  const [open, setOpen] = useState(false)
  const requests = useQuery({
    queryKey: ['leave-requests', 'of', employeeId, page],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/leave-requests', { params: { query: { employeeId, page, size: PAGE } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const show = (next: Shows) => {
    setShows(next)
    setOpen(true)
  }
  const close = () => setOpen(false)
  const failed = leave.error ?? requests.error
  if (failed) return <p role="alert">{refusedText(t, failed)}</p>
  if (!leave.data || !requests.data)
    return (
      <div role="status" aria-label={t('app.loading')}>
        <Skeleton className="h-64 w-full" />
      </div>
    )
  const { kinds, canManage } = leave.data
  const withBalance = kinds.filter((k) => k.kind.balance)
  const request = shows.what === 'request' ? requests.data.items.find((r) => r.request.id === shows.id) : undefined
  const balance = shows.what === 'balance' ? withBalance.find((k) => k.kind.typeId === shows.typeId) : undefined
  return (
    <div className="flex flex-col gap-5">
      {kinds.length === 0 && <p className="text-sm text-muted-foreground">{t('leave.hr.noKinds')}</p>}
      {withBalance.length > 0 && (
        <SectionCard icon={Plane} title={t('leave.mine.balances')} about={t(canManage ? 'leave.hr.balancesChange' : 'leave.hr.balancesSee')}>
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-[repeat(auto-fill,minmax(13rem,1fr))]">
            {withBalance.map((k) => (
              <BalanceCard key={k.kind.typeId} kind={k.kind} format={format} open={() => show({ what: 'balance', typeId: k.kind.typeId })} />
            ))}
          </div>
        </SectionCard>
      )}
      <SectionCard
        icon={CalendarDays}
        title={t('leave.hr.title')}
        padded={false}
        action={
          canManage &&
          kinds.length > 0 && (
            <Button onClick={() => show({ what: 'enter' })}>
              <Plus aria-hidden />
              {t('leave.hr.enter')}
            </Button>
          )
        }
      >
        {requests.data.items.length === 0 ? (
          <p className="px-4 py-8 text-center text-sm text-muted-foreground sm:px-5">{t('leave.hr.noneYet')}</p>
        ) : (
          <TeamLeaveLines items={requests.data.items} named={false} format={format} open={(r) => show({ what: 'request', id: r.request.id })} />
        )}
        <Pager page={page} pages={Math.ceil(requests.data.total / PAGE)} onPage={setPage} />
      </SectionCard>
      <OptionalHolidaysCard employeeId={employeeId} format={format} />
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{balance?.kind.name ?? request?.request.leaveType ?? t('leave.hr.enterFor', { name })}</SheetTitle>
          </SheetHeader>
          {balance ? (
            <BalanceSheet key={balance.kind.typeId} employeeId={employeeId} kind={balance} canManage={canManage} />
          ) : request ? (
            <TeamLeaveDetail key={request.request.id} item={request} close={close} />
          ) : (
            shows.what === 'enter' && <EnterLeaveForm person={{ id: employeeId, label: name }} close={close} />
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}

/** One balance: how it comes about, and what HR can do with it. */
function BalanceSheet({ employeeId, kind, canManage }: { employeeId: string; kind: HrKind; canManage: boolean }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const [form, setForm] = useState<'adjust' | 'case' | 'compOff' | 'opening' | 'payout'>()
  const compOff = !!kind.kind.earned
  const typeId = kind.kind.typeId
  const load = async () => {
    const { data, error } = await api.GET('/api/v1/employees/{employeeId}/leave/kinds/{typeId}/lines', { params: { path: { employeeId, typeId } } })
    if (!data) throw new Refused(error)
    return data
  }
  const Form = form === 'adjust' ? AdjustForm : form === 'case' ? CaseForm : form === 'compOff' ? CompOffForm : form === 'payout' ? PayoutForm : OpeningForm
  return (
    <>
      {canManage && form && <Form employeeId={employeeId} kind={kind} back={() => setForm(undefined)} />}
      {canManage && !form && (
        <div className="flex flex-wrap gap-2 px-5 pb-5">
          {compOff && (
            <Button size="sm" variant="outline" onClick={() => setForm('compOff')}>
              {t('leave.hr.giveCompOff')}
            </Button>
          )}
          <Button size="sm" variant="outline" onClick={() => setForm('adjust')}>
            {t(compOff ? 'leave.hr.take' : 'leave.hr.adjust')}
          </Button>
          {!compOff && (
            <Button size="sm" variant="outline" onClick={() => setForm(kind.byCase ? 'case' : 'opening')}>
              {t(kind.byCase ? 'leave.hr.giveCase' : 'leave.hr.opening')}
            </Button>
          )}
          {kind.yearEnd?.canWish && (
            <Button size="sm" variant="outline" onClick={() => setForm('payout')}>
              {t('leave.end.payOut')}
            </Button>
          )}
        </div>
      )}
      {kind.yearEnd && !form && <YearEndNote yearEnd={kind.yearEnd} format={format} />}
      <BalanceLines kind={kind.kind} format={format} queryKey={['employees', employeeId, 'leave', 'lines', typeId]} load={load} />
    </>
  )
}
