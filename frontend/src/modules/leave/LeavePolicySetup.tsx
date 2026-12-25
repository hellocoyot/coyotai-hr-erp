import { useQuery } from '@tanstack/react-query'
import { Building2, ChevronRight, CircleAlert, CircleCheck, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { LeaveCheckCard } from './LeaveCheckCard'
import { LeavePolicyForm } from './LeavePolicyForm'
import { LeavePolicyOrder } from './LeavePolicyOrder'
import { LeavePolicyPage } from './LeavePolicyPage'
import { LeaveYearForm } from './LeaveYearForm'
import { useLeavePolicies, useLeaveSettings } from './useLeave'
import { WhoText } from './WhoText'

type Panel = { kind: 'add' | 'order' | 'year'; legalEntityId: string }

/** Setup → Leave policies: each legal company's leave year and policies, and a check of one person. */
export function LeavePolicySetup() {
  const { t } = useTranslation()
  const settings = useLeaveSettings()
  const policies = useLeavePolicies()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const [opened, setOpened] = useState<string>()
  const [panel, setPanel] = useState<Panel>()
  const coverage = useQuery({
    queryKey: ['leave', 'coverage'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/leave-policies/coverage')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (settings.isError || policies.isError) return <p role="alert">{t('error.unknown')}</p>
  if (!settings.data || !policies.data) {
    return (
      <div role="status" aria-label={t('app.loading')}>
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  if (opened) {
    return <LeavePolicyPage key={opened} id={opened} settings={settings.data} policies={policies.data} dateFormat={dateFormat} back={() => setOpened(undefined)} open={setOpened} />
  }
  const of = (legalEntityId: string) => policies.data.filter((p) => p.legalEntityId === legalEntityId)
  const chosen = panel && settings.data.find((s) => s.legalEntityId === panel.legalEntityId)
  const close = () => setPanel(undefined)
  return (
    <>
      <PageHeader
        title={t('setup.tabs.leave-policies')}
        description={t('leave.policy.about')}
        action={
          settings.data.length > 0 && (
            <Button onClick={() => setPanel({ kind: 'add', legalEntityId: settings.data[0].legalEntityId })}>
              <Plus aria-hidden />
              {t('leave.policy.add')}
            </Button>
          )
        }
      />
      {settings.data.length === 0 && <p className="text-sm">{t('setup.branch.needCompany')}</p>}
      {coverage.data && coverage.data.employees > 0 && (
        <p className={`flex items-center gap-3 rounded-xl px-4 py-3 text-sm font-medium sm:px-5 ${coverage.data.withoutPolicy === 0 ? 'bg-success-soft text-success' : 'bg-warning-soft text-warning'}`}>
          {coverage.data.withoutPolicy === 0 ? <CircleCheck aria-hidden className="size-5 shrink-0" /> : <CircleAlert aria-hidden className="size-5 shrink-0" />}
          <span>{coverage.data.withoutPolicy === 0 ? t('leave.policy.allCovered') : t('leave.policy.notCovered', { count: coverage.data.withoutPolicy, all: coverage.data.employees })}</span>
        </p>
      )}
      {settings.data.map((s) => (
        <SectionCard
          key={s.legalEntityId}
          icon={Building2}
          padded={false}
          title={s.legalEntityName}
          about={
            <>
              <p>{t('leave.year.running', { from: formatDate(s.yearStart, dateFormat), to: formatDate(s.yearEnd, dateFormat) })}</p>
              <p>{t('leave.joiner.now', { rule: t(`leave.joiner.${s.joinerRule}`) })}</p>
              {s.nextStart && s.nextStartMonth && <p className="text-foreground">{t('leave.year.next', { month: t(`setup.month.${s.nextStartMonth}`), date: formatDate(s.nextStart, dateFormat) })}</p>}
              {s.nextJoinerFrom && s.nextJoinerRule && <p className="text-foreground">{t('leave.joiner.next', { rule: t(`leave.joiner.${s.nextJoinerRule}`), date: formatDate(s.nextJoinerFrom, dateFormat) })}</p>}
            </>
          }
          action={
            <div className="flex flex-wrap gap-2">
              {of(s.legalEntityId).length > 1 && (
                <Button size="sm" variant="outline" onClick={() => setPanel({ kind: 'order', legalEntityId: s.legalEntityId })}>
                  {t('leave.policy.order')}
                </Button>
              )}
              <Button size="sm" variant="outline" onClick={() => setPanel({ kind: 'year', legalEntityId: s.legalEntityId })}>
                {t('leave.year.change')}
              </Button>
            </div>
          }
        >
          {of(s.legalEntityId).length === 0 && <p className="px-5 py-8 text-center text-sm text-muted-foreground">{t('leave.policy.none')}</p>}
          {of(s.legalEntityId).length > 0 && (
            <ol className="divide-y">
              {of(s.legalEntityId).map((p, i) => (
                <li key={p.id} className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3 px-4 py-4 transition-colors hover:bg-muted/50 sm:px-5">
                  <div className={`flex min-w-0 flex-1 basis-72 flex-col gap-0.5 ${p.active ? '' : 'opacity-60'}`}>
                    <span className="flex flex-wrap items-center gap-2">
                      <span className="font-semibold break-words">
                        {i + 1}. {p.name}
                      </span>
                      {p.sample && <Badge variant="warning">{t('leave.policy.sample')}</Badge>}
                      {!p.active && <Badge variant="outline">{t('setup.off')}</Badge>}
                    </span>
                    <WhoText people={p.people} />
                    <span className="text-sm text-muted-foreground">{p.leaveTypes.length > 0 ? p.leaveTypes.join(', ') : t('leave.policy.noTypes')}</span>
                  </div>
                  <Button size="sm" variant="outline" aria-label={`${t('leave.policy.open')}: ${p.name}`} onClick={() => setOpened(p.id)}>
                    {t('leave.policy.open')}
                    <ChevronRight aria-hidden className="rtl:rotate-180" />
                  </Button>
                </li>
              ))}
            </ol>
          )}
        </SectionCard>
      ))}
      {policies.data.length > 0 && <LeaveCheckCard dateFormat={dateFormat} />}
      <Sheet open={!!panel} onOpenChange={(open) => !open && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{panel ? t(panel.kind === 'add' ? 'leave.policy.add' : panel.kind === 'order' ? 'leave.policy.order' : 'leave.year.change') : ''}</SheetTitle>
          </SheetHeader>
          {panel?.kind === 'add' && (
            <LeavePolicyForm
              legalEntityId={panel.legalEntityId}
              settings={settings.data}
              policies={policies.data}
              close={(created) => {
                close()
                if (created) setOpened(created)
              }}
            />
          )}
          {panel?.kind === 'order' && <LeavePolicyOrder legalEntityId={panel.legalEntityId} policies={of(panel.legalEntityId)} close={close} />}
          {panel?.kind === 'year' && chosen && <LeaveYearForm settings={chosen} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
