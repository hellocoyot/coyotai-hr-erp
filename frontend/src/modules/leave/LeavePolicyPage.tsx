import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CalendarHeart, CalendarPlus, CalendarX2, History as HistoryIcon, UsersRound } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import { type DateFormat, formatDate } from '../company/format'
import { LeavePolicyForm } from './LeavePolicyForm'
import { LeaveRuleForm, LeaveRuleRemove } from './LeaveRuleForm'
import { changedValue, describeRule, type HistoryLine, type LeavePolicy, type LeaveRule, type LeaveSettings, type LeaveType, Refused, refusedText } from './leaveValues'
import { useLeaveTypes } from './useLeave'
import { WhoText } from './WhoText'

type Props = { id: string; settings: LeaveSettings[]; policies: LeavePolicy[]; dateFormat: DateFormat; back: () => void; open: (id: string) => void }
type Panel = { kind: 'people' } | { kind: 'copy' } | { kind: 'rule'; type: LeaveType; rule?: LeaveRule } | { kind: 'remove'; type: LeaveType }

/** One leave policy: who it is for, its kinds of leave with their rules, and what changed when. */
export function LeavePolicyPage({ id, settings, policies, dateFormat, back, open }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const types = useLeaveTypes()
  const [panel, setPanel] = useState<Panel>()
  const detail = useQuery({
    queryKey: ['leave', 'policy', id],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/leave-policies/{id}', { params: { path: { id } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const confirm = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/leave-policies/{id}/confirm', { params: { path: { id } } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: () => toast.success(t('setup.saved')),
    onError: (error) => toast.error(refusedText(t, error)),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['leave'] }),
  })
  const backButton = (
    <Button variant="ghost" size="sm" className="-ms-2.5 -mb-3 self-start text-muted-foreground" onClick={back}>
      <ArrowLeft aria-hidden className="rtl:rotate-180" />
      {t('leave.policy.back')}
    </Button>
  )
  if (detail.isError || types.isError) {
    return (
      <>
        {backButton}
        <p role="alert">{t('error.unknown')}</p>
      </>
    )
  }
  if (!detail.data || !types.data) {
    return (
      <div role="status" aria-label={t('app.loading')}>
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  const { policy, rules, history } = detail.data
  const ruleOf = (type: LeaveType) => rules.find((r) => r.leaveTypeId === type.id)
  const given = types.data.filter((type) => ruleOf(type))
  const notGiven = types.data.filter((type) => !ruleOf(type) && type.active && type.kind !== 'LOSS_OF_PAY')
  const close = () => setPanel(undefined)
  const title = !panel ? '' : panel.kind === 'people' ? t('leave.policy.change') : panel.kind === 'copy' ? t('leave.policy.copy') : panel.type.name
  return (
    <>
      {backButton}
      <PageHeader
        title={policy.name}
        description={`${settings.find((s) => s.legalEntityId === policy.legalEntityId)?.legalEntityName} · ${t('leave.policy.since', { date: formatDate(policy.startsOn, dateFormat) })}`}
        action={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setPanel({ kind: 'copy' })}>
              {t('leave.policy.copy')}
            </Button>
            <Button variant={policy.sample ? 'outline' : 'default'} onClick={() => setPanel({ kind: 'people' })}>
              {t('leave.policy.change')}
            </Button>
            {policy.sample && (
              <Button disabled={confirm.isPending} onClick={() => confirm.mutate()}>
                {t('leave.policy.confirm')}
              </Button>
            )}
          </div>
        }
      />
      <SectionCard
        icon={UsersRound}
        title={<WhoText people={policy.people} heading />}
        about={policy.nextPeopleChange && t('leave.policy.nextChange', { date: formatDate(policy.nextPeopleChange, dateFormat) })}
        padded={false}
        action={
          <div className="flex flex-wrap gap-2 empty:hidden">
            {policy.sample && <Badge variant="warning">{t('leave.policy.sample')}</Badge>}
            {!policy.active && <Badge variant="outline">{t('setup.off')}</Badge>}
          </div>
        }
      >
        {policy.sample && <p className="px-4 py-3.5 text-sm sm:px-5">{t('leave.policy.sampleAbout')}</p>}
      </SectionCard>
      <section className="flex flex-col gap-3">
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('leave.policy.types')}</h2>
        <ListCard label={t('leave.policy.types')}>
          {given.map((type) => {
            const r = ruleOf(type)!
            return (
              <ListRow
                key={type.id}
                icon={CalendarHeart}
                title={type.name}
                actions={
                  <>
                    <Button size="sm" variant="outline" aria-label={`${t('setup.edit')}: ${type.name}`} onClick={() => setPanel({ kind: 'rule', type, rule: r.rule })}>
                      {t('setup.edit')}
                    </Button>
                    <Button size="sm" variant="ghost" className="text-muted-foreground" aria-label={`${t('leave.policy.takeOut')}: ${type.name}`} onClick={() => setPanel({ kind: 'remove', type })}>
                      {t('leave.policy.takeOut')}
                    </Button>
                  </>
                }
              >
                <ul className="mt-1 list-disc ps-4 text-muted-foreground marker:text-primary/50">
                  {describeRule(t, r.rule).map((line) => (
                    <li key={line}>{line}</li>
                  ))}
                </ul>
                {r.nextChange && <p className="mt-1">{t('leave.policy.nextChange', { date: formatDate(r.nextChange, dateFormat) })}</p>}
              </ListRow>
            )
          })}
          <ListRow icon={CalendarX2} title={types.data.find((type) => type.kind === 'LOSS_OF_PAY')?.name}>
            <p className="mt-0.5 text-muted-foreground">{t('leave.policy.lossOfPay')}</p>
          </ListRow>
        </ListCard>
        {notGiven.length > 0 && (
          <SectionCard icon={CalendarPlus} title={t('leave.policy.notGiven')} padded={false}>
            <ul className="divide-y">
              {notGiven.map((type) => (
                <li key={type.id} className="flex items-center justify-between gap-3 px-4 py-2.5 text-sm font-medium sm:px-5">
                  <span className="min-w-0 break-words">{type.name}</span>
                  <Button size="sm" variant="outline" aria-label={`${t('setup.add')}: ${type.name}`} onClick={() => setPanel({ kind: 'rule', type })}>
                    {t('setup.add')}
                  </Button>
                </li>
              ))}
            </ul>
          </SectionCard>
        )}
      </section>
      <History lines={history} dateFormat={dateFormat} />
      <Sheet open={!!panel} onOpenChange={(isOpen) => !isOpen && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{title}</SheetTitle>
          </SheetHeader>
          {panel?.kind === 'people' && <LeavePolicyForm policy={policy} settings={settings} policies={policies} close={close} />}
          {panel?.kind === 'copy' && (
            <LeavePolicyForm
              copyOf={policy}
              settings={settings}
              policies={policies}
              close={(created) => {
                close()
                if (created) open(created)
              }}
            />
          )}
          {panel?.kind === 'rule' && <LeaveRuleForm policy={policy} type={panel.type} rule={panel.rule} close={close} />}
          {panel?.kind === 'remove' && <LeaveRuleRemove policy={policy} type={panel.type} close={close} />}
        </SheetContent>
      </Sheet>
    </>
  )
}

function History({ lines, dateFormat }: { lines: HistoryLine[]; dateFormat: DateFormat }) {
  const { t } = useTranslation()
  return (
    <SectionCard icon={HistoryIcon} title={t('leave.history.title')} padded={false}>
      <ul className="divide-y text-sm">
        {lines.map((line, i) => (
          <li key={i} className="px-4 py-3 sm:px-5">
            <span className="font-medium">{t('leave.history.from', { date: formatDate(line.validFrom, dateFormat) })}</span> {t(`leave.history.kind.${line.kind}`, { type: line.leaveType })}
            {line.changes.map((c) => (
              <span key={c.field} className="block">
                {t(`leave.field.${c.field}`)}: {changedValue(t, c.field, c.from)} → {changedValue(t, c.field, c.to)}
              </span>
            ))}
            <span className="block text-muted-foreground">
              {line.by ? t('leave.history.by', { name: line.by, date: formatDate(new Date(line.at), dateFormat) }) : t('leave.history.on', { date: formatDate(new Date(line.at), dateFormat) })}
            </span>
          </li>
        ))}
      </ul>
    </SectionCard>
  )
}
