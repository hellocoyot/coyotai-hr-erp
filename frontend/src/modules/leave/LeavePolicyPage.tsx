import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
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
    <Button variant="ghost" size="sm" className="self-start" onClick={back}>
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
      <Card className="gap-3 p-5">
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="text-xl font-semibold break-words">{policy.name}</h1>
          {policy.sample && <Badge variant="warning">{t('leave.policy.sample')}</Badge>}
          {!policy.active && <Badge variant="outline">{t('setup.off')}</Badge>}
        </div>
        <p className="text-sm text-muted-foreground">
          {settings.find((s) => s.legalEntityId === policy.legalEntityId)?.legalEntityName} · {t('leave.policy.since', { date: formatDate(policy.startsOn, dateFormat) })}
        </p>
        <WhoText people={policy.people} />
        {policy.nextPeopleChange && <p className="text-sm">{t('leave.policy.nextChange', { date: formatDate(policy.nextPeopleChange, dateFormat) })}</p>}
        {policy.sample && <p className="text-sm">{t('leave.policy.sampleAbout')}</p>}
        <div className="flex flex-wrap gap-2 pt-1">
          {policy.sample && (
            <Button size="sm" disabled={confirm.isPending} onClick={() => confirm.mutate()}>
              {t('leave.policy.confirm')}
            </Button>
          )}
          <Button size="sm" variant="outline" onClick={() => setPanel({ kind: 'people' })}>
            {t('leave.policy.change')}
          </Button>
          <Button size="sm" variant="outline" onClick={() => setPanel({ kind: 'copy' })}>
            {t('leave.policy.copy')}
          </Button>
        </div>
      </Card>
      <section className="flex flex-col gap-3">
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('leave.policy.types')}</h2>
        {given.map((type) => {
          const r = ruleOf(type)!
          return (
            <Card key={type.id} className="gap-2 p-5">
              <h3 className="font-medium">{type.name}</h3>
              <ul className="list-disc ps-5 text-sm text-muted-foreground">
                {describeRule(t, r.rule).map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
              {r.nextChange && <p className="text-sm">{t('leave.policy.nextChange', { date: formatDate(r.nextChange, dateFormat) })}</p>}
              <div className="flex gap-2 pt-1">
                <Button size="sm" variant="outline" aria-label={`${t('setup.edit')}: ${type.name}`} onClick={() => setPanel({ kind: 'rule', type, rule: r.rule })}>
                  {t('setup.edit')}
                </Button>
                <Button size="sm" variant="ghost" aria-label={`${t('leave.policy.takeOut')}: ${type.name}`} onClick={() => setPanel({ kind: 'remove', type })}>
                  {t('leave.policy.takeOut')}
                </Button>
              </div>
            </Card>
          )
        })}
        <Card className="gap-1 p-5">
          <h3 className="font-medium">{types.data.find((type) => type.kind === 'LOSS_OF_PAY')?.name}</h3>
          <p className="text-sm text-muted-foreground">{t('leave.policy.lossOfPay')}</p>
        </Card>
        {notGiven.length > 0 && (
          <Card className="gap-3 p-5">
            <h3 className="font-medium">{t('leave.policy.notGiven')}</h3>
            <ul className="flex flex-col gap-2">
              {notGiven.map((type) => (
                <li key={type.id} className="flex items-center justify-between gap-2 text-sm">
                  {type.name}
                  <Button size="sm" variant="outline" aria-label={`${t('setup.add')}: ${type.name}`} onClick={() => setPanel({ kind: 'rule', type })}>
                    {t('setup.add')}
                  </Button>
                </li>
              ))}
            </ul>
          </Card>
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
    <Card className="gap-3 p-5">
      <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('leave.history.title')}</h2>
      <ul className="flex flex-col gap-3 text-sm">
        {lines.map((line, i) => (
          <li key={i}>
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
    </Card>
  )
}
