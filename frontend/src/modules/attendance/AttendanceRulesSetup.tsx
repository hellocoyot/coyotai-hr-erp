import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlarmClockPlus, BellRing, CalendarClock, CalendarHeart, CalendarPlus, ChevronLeft, ChevronRight, FilePen, Lock, LockOpen, Timer } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { cn } from 'cn'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { CheckField, Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { SaveBar, SectionCard } from '../../components/SectionCard'
import { useCan } from '../tenancy/useCompanies'
import { AttendanceStart } from './AttendanceStart'
import { minutesOfHours } from './shiftValues'

type Rules = components['schemas']['AttendanceRulesView']
type Month = components['schemas']['AttendanceMonth']

/** Setup → Attendance rules: overtime, work on days off, the missing-punch alerts, and locking finished months. */
export function AttendanceRulesSetup() {
  const { t } = useTranslation()
  const canLock = useCan('attendance.lock')
  const rules = useQuery({
    queryKey: ['attendance-rules'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/attendance/rules')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  return (
    <>
      <PageHeader title={t('setup.tabs.attendance-rules')} description={t('time.attendance.rules.about')} />
      <AttendanceStart />
      {rules.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {rules.isError && <p role="alert">{t('error.unknown')}</p>}
      {rules.isSuccess && <RulesForm key={rules.data.version} rules={rules.data} />}
      {canLock && <MonthLocks />}
    </>
  )
}

function RulesForm({ rules }: { rules: Rules }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [min, setMin] = useState(String(rules.overtimeMinMinutes))
  const [limit, setLimit] = useState(String(rules.overtimeDailyLimitMinutes / 60))
  const [approval, setApproval] = useState(rules.overtimeNeedsApproval)
  const [working, setWorking] = useState(String(rules.overtimeRateWorking))
  const [alertIn, setAlertIn] = useState(String(rules.missingInAlertMinutes))
  const [alertOut, setAlertOut] = useState(String(rules.missingOutAlertMinutes))
  const [requests, setRequests] = useState(String(rules.correctionMonthlyLimit))
  const [dayOffApproval, setDayOffApproval] = useState(rules.dayOffNeedsApproval)
  const [answer, setAnswer] = useState(rules.extraWorkAnswer)
  const [lateFirst, setLateFirst] = useState(rules.overtimeLateFirst)
  const [weeklyOff, setWeeklyOff] = useState(rules.weeklyOffBenefit)
  const [holiday, setHoliday] = useState(rules.holidayBenefit)
  const [extra, setExtra] = useState(rules.extraShifts)
  const [counts, setCounts] = useState(rules.extraShiftCounts)
  const [limited, setLimited] = useState(rules.extraShiftLimited)
  const [longDuty, setLongDuty] = useState(rules.longDutyMinutes ? String(rules.longDutyMinutes / 60) : '')
  const [rulesFrom, setRulesFrom] = useState('')
  const [problem, setProblem] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const limitMinutes = minutesOfHours(limit)
      const longDutyMinutes = longDuty.trim() ? minutesOfHours(longDuty) : 0
      const whole = (text: string) => (/^\d+$/.test(text.trim()) ? Number(text.trim()) : NaN)
      const rate = (text: string) => Number(text.trim().replace(',', '.'))
      if (limitMinutes === null || longDutyMinutes === null || Number.isNaN(whole(min)) || Number.isNaN(whole(alertIn)) || Number.isNaN(whole(alertOut)) || Number.isNaN(whole(requests)) || !(rate(working) >= 1)) {
        throw new Error('rules.check')
      }
      const { error, response } = await api.PUT('/api/v1/attendance/rules', {
        body: {
          overtimeMinMinutes: whole(min),
          overtimeDailyLimitMinutes: limitMinutes,
          overtimeNeedsApproval: approval,
          overtimeRateWorking: rate(working),
          missingInAlertMinutes: whole(alertIn),
          missingOutAlertMinutes: whole(alertOut),
          version: rules.version,
          dayOffNeedsApproval: dayOffApproval,
          extraWorkAnswer: answer,
          overtimeLateFirst: lateFirst,
          weeklyOffBenefit: weeklyOff,
          holidayBenefit: holiday,
          extraShifts: extra,
          extraShiftCounts: counts,
          extraShiftLimited: limited,
          longDutyMinutes,
          rulesFrom: rulesFrom || undefined,
          correctionMonthlyLimit: whole(requests),
        },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      setProblem('')
      toast.success(t('time.attendance.rules.saved'))
      await queryClient.invalidateQueries({ queryKey: ['attendance-rules'] })
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  return (
    <div className="flex flex-col gap-5">
      <SectionCard icon={AlarmClockPlus} title={t('time.attendance.rules.askTitle')} about={t('time.attendance.rules.askAbout')}>
        <CheckField label={t('time.attendance.rules.answer')} hint={t('time.attendance.rules.answerHint')} checked={answer} onChange={(e) => setAnswer(e.target.checked)} />
      </SectionCard>
      <SectionCard icon={Timer} title={t('time.attendance.rules.overtimeTitle')} about={t('time.attendance.rules.overtimeAbout')}>
        <div className="grid items-end gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <Field label={t('time.attendance.rules.min')} type="number" inputMode="numeric" min={0} max={600} value={min} onChange={(e) => setMin(e.target.value)} />
          <Field label={t('time.attendance.rules.limit')} type="number" inputMode="decimal" step="0.5" min={0.5} max={16} value={limit} onChange={(e) => setLimit(e.target.value)} />
          <Field label={t('time.attendance.rules.rateWorking')} type="number" inputMode="decimal" step="0.05" min={1} max={5} value={working} onChange={(e) => setWorking(e.target.value)} />
        </div>
        <p className="-mt-1.5 text-sm text-muted-foreground">{t('time.attendance.rules.rateHint')}</p>
        <CheckField label={t('time.attendance.rules.lateFirst')} hint={t('time.attendance.rules.lateFirstHint')} checked={lateFirst} onChange={(e) => setLateFirst(e.target.checked)} />
        <CheckField label={t('time.attendance.rules.approval')} hint={t('time.attendance.rules.approvalHint')} checked={approval} onChange={(e) => setApproval(e.target.checked)} />
      </SectionCard>
      <SectionCard icon={CalendarHeart} title={t('time.attendance.rules.dayOffTitle')} about={t('time.attendance.rules.dayOffAbout')}>
        <div className="grid items-end gap-4 sm:grid-cols-2">
          <BenefitField label={t('time.attendance.rules.weeklyOffBenefit')} value={weeklyOff} change={setWeeklyOff} />
          <BenefitField label={t('time.attendance.rules.holidayBenefit')} value={holiday} change={setHoliday} />
        </div>
        {weeklyOff === 'EXTRA_PAY' && <p className="text-sm text-warning">{t('time.attendance.rules.payOnlyHint')}</p>}
        <p className="text-sm text-muted-foreground">{t('time.attendance.rules.benefitHint')}</p>
        <CheckField label={t('time.attendance.rules.dayOffApproval')} hint={t('time.attendance.rules.dayOffApprovalHint')} checked={dayOffApproval} onChange={(e) => setDayOffApproval(e.target.checked)} />
      </SectionCard>
      <SectionCard icon={CalendarPlus} title={t('time.attendance.rules.extraTitle')} about={t('time.attendance.rules.extraAbout')}>
        <CheckField label={t('time.attendance.rules.extra')} hint={t('time.attendance.rules.extraHint')} checked={extra} onChange={(e) => setExtra(e.target.checked)} />
        {extra && (
          <>
            <div className="sm:max-w-md">
              <SelectField label={t('time.attendance.rules.extraCounts')} value={counts} onChange={(e) => setCounts(e.target.value as Rules['extraShiftCounts'])}>
                <option value="OVERTIME">{t('time.attendance.rules.extraAsOvertime')}</option>
                <option value="SECOND_SHIFT">{t('time.attendance.rules.extraAsShift')}</option>
              </SelectField>
            </div>
            {counts === 'OVERTIME' && <CheckField label={t('time.attendance.rules.extraLimited')} hint={t('time.attendance.rules.extraLimitedHint')} checked={limited} onChange={(e) => setLimited(e.target.checked)} />}
          </>
        )}
        <div className="grid items-end gap-x-4 gap-y-1.5 sm:grid-cols-[16rem_1fr]">
          <Field label={t('time.attendance.rules.longDuty')} type="number" inputMode="decimal" step="0.5" min={4} max={48} value={longDuty} onChange={(e) => setLongDuty(e.target.value)} />
          <p className="text-sm text-muted-foreground sm:pb-1">{t('time.attendance.rules.longDutyHint')}</p>
        </div>
      </SectionCard>
      <SectionCard icon={CalendarClock} title={t('time.attendance.rules.fromTitle')}>
        <div className="grid items-end gap-x-4 gap-y-1.5 sm:grid-cols-[16rem_1fr]">
          <Field label={t('time.attendance.rules.rulesFrom')} type="date" value={rulesFrom} onChange={(e) => setRulesFrom(e.target.value)} />
          <p className="text-sm text-muted-foreground sm:pb-2.5">{t('time.attendance.rules.fromHint')}</p>
        </div>
      </SectionCard>
      <SectionCard icon={BellRing} title={t('time.attendance.rules.alertsTitle')} about={t('time.attendance.rules.alertsHint')}>
        <div className="grid items-end gap-4 sm:grid-cols-2">
          <Field label={t('time.attendance.rules.alertIn')} type="number" inputMode="numeric" min={5} max={480} value={alertIn} onChange={(e) => setAlertIn(e.target.value)} />
          <Field label={t('time.attendance.rules.alertOut')} type="number" inputMode="numeric" min={5} max={480} value={alertOut} onChange={(e) => setAlertOut(e.target.value)} />
        </div>
      </SectionCard>
      <SectionCard icon={FilePen} title={t('time.attendance.rules.requestsTitle')}>
        <div className="sm:max-w-md">
          <Field label={t('time.attendance.rules.requestLimit')} type="number" inputMode="numeric" min={0} max={100} value={requests} onChange={(e) => setRequests(e.target.value)} />
        </div>
      </SectionCard>
      <SaveBar problem={problem}>
        <Button size="lg" disabled={save.isPending} onClick={() => save.mutate()}>
          {t('setup.save')}
        </Button>
      </SaveBar>
    </div>
  )
}

/** What work on a day off earns: the same four choices for weekly offs and for holidays. */
function BenefitField({ label, value, change }: { label: string; value: Rules['weeklyOffBenefit']; change: (value: Rules['weeklyOffBenefit']) => void }) {
  const { t } = useTranslation()
  return (
    <SelectField label={label} value={value} onChange={(e) => change(e.target.value as typeof value)}>
      {(['COMP_OFF', 'EXTRA_PAY', 'BOTH', 'EMPLOYEE_CHOOSES'] as const).map((b) => (
        <option key={b} value={b}>
          {t(`time.extra.benefit.${b}`)}
        </option>
      ))}
    </SelectField>
  )
}

function MonthLocks() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [year, setYear] = useState(() => new Date().getFullYear())
  const [unlocking, setUnlocking] = useState<Month>()
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState('')
  const [noShift, setNoShift] = useState(false)
  const [blockers, setBlockers] = useState<string[]>([])
  const canAssign = useCan('attendance.assign')
  const months = useQuery({
    queryKey: ['attendance-months', year],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/months', { params: { query: { year } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const change = useMutation({
    mutationFn: async (p: { month: Month; unlock: boolean }) => {
      const body = { legalEntityId: p.month.legalEntityId, month: p.month.monthStart }
      const result = p.unlock
        ? await api.POST('/api/v1/attendance/months/unlock', { body: { ...body, reason } })
        : await api.POST('/api/v1/attendance/months/lock', { body })
      if (!result.response.ok) {
        setBlockers((result.error as { items?: string[] } | undefined)?.items ?? [])
        throw new Error(errorCode(result.error))
      }
    },
    onSuccess: async (_, p) => {
      setProblem('')
      setBlockers([])
      setUnlocking(undefined)
      setReason('')
      toast.success(t(p.unlock ? 'time.attendance.lock.unlocked' : 'time.attendance.lock.locked'))
      await queryClient.invalidateQueries({ queryKey: ['attendance-months'] })
    },
    onError: (error) => {
      setProblem(t(`error.${error.message}`, t('error.unknown')))
      setNoShift(error.message === 'lock.no-shift')
    },
  })
  const [today] = useState(() => new Date())
  const finished = (monthStart: string) => {
    const [y, m] = monthStart.split('-').map(Number)
    return y < today.getFullYear() || (y === today.getFullYear() && m - 1 < today.getMonth())
  }
  const entities = [...new Set((months.data?.months ?? []).map((m) => m.legalEntityId))]
  const close = () => {
    setUnlocking(undefined)
    setReason('')
    setProblem('')
  }
  const trouble = problem && (
    <div role="alert" className="rounded-lg bg-danger-soft px-3.5 py-3 text-sm text-danger">
      {problem}
      {blockers.map((item) => (
        <span key={item} className="block">
          {item}
        </span>
      ))}
      {noShift && canAssign && (
        <Link to="/people/attendance?noShift=1" className="mt-1.5 inline-block font-medium underline underline-offset-4">
          {t('time.noShift.give')}
        </Link>
      )}
    </div>
  )
  return (
    <SectionCard
      icon={Lock}
      title={t('time.attendance.lock.title')}
      about={t('time.attendance.lock.about')}
      action={
        <div className="flex items-center gap-1">
          <Button variant="outline" size="icon-sm" aria-label={String(year - 1)} onClick={() => setYear(year - 1)}>
            <ChevronLeft aria-hidden className="rtl:rotate-180" />
          </Button>
          <span className="w-14 text-center font-semibold tabular-nums">{year}</span>
          <Button variant="outline" size="icon-sm" aria-label={String(year + 1)} onClick={() => setYear(year + 1)}>
            <ChevronRight aria-hidden className="rtl:rotate-180" />
          </Button>
        </div>
      }
    >
      {!unlocking && trouble}
      {months.isPending && <Skeleton className="h-24 w-full" />}
      {months.isError && <p role="alert">{t('error.unknown')}</p>}
      {months.isSuccess &&
        entities.map((id) => {
          const own = months.data.months.filter((m) => m.legalEntityId === id)
          return (
            <div key={id} className="flex flex-col gap-2.5">
              <h3 className="font-sans text-sm font-semibold break-words">{own[0].legalEntityName}</h3>
              <ul className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
                {own.map((m) => {
                  const name = new Date(`${m.monthStart}T00:00:00`).toLocaleDateString(undefined, { month: 'long' })
                  const over = finished(m.monthStart)
                  return (
                    <li key={m.monthStart} className={cn('flex min-h-13 items-center justify-between gap-2 rounded-lg border py-2 ps-3.5 pe-2 text-sm', m.locked && 'border-primary/30 bg-accent/60', !m.locked && !over && 'border-dashed text-muted-foreground')}>
                      <span className="flex items-center gap-2.5 font-medium">
                        {m.locked ? <Lock aria-hidden className="size-4 text-primary" /> : <LockOpen aria-hidden className="size-4 text-muted-foreground" />}
                        {name}
                        <span className="sr-only">{t(m.locked ? 'time.attendance.lock.isLocked' : 'time.attendance.lock.isOpen')}</span>
                      </span>
                      {m.locked ? (
                        months.data.canUnlock && (
                          <Button size="sm" variant="ghost" onClick={() => { setUnlocking(m); setProblem(''); setBlockers([]) }}>
                            {t('time.attendance.lock.unlock')}
                          </Button>
                        )
                      ) : over ? (
                        <Button size="sm" variant="outline" disabled={change.isPending} onClick={() => change.mutate({ month: m, unlock: false })}>
                          {t('time.attendance.lock.lock')}
                        </Button>
                      ) : (
                        <span className="pe-1.5 text-xs">{t('time.attendance.lock.running')}</span>
                      )}
                    </li>
                  )
                })}
              </ul>
            </div>
          )
        })}
      <Sheet open={!!unlocking} onOpenChange={(open) => !open && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.attendance.lock.unlock')}</SheetTitle>
          </SheetHeader>
          {unlocking && (
            <div className="flex flex-col gap-4 px-5 pb-6">
              <Field label={t('time.attendance.lock.reason', { month: unlocking.monthStart.slice(0, 7), company: unlocking.legalEntityName })} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
              {trouble}
              <div className="flex flex-col gap-2">
                <Button size="lg" disabled={change.isPending || reason.trim().length < 5} onClick={() => change.mutate({ month: unlocking, unlock: true })}>
                  {t('time.attendance.lock.unlock')}
                </Button>
                <Button size="lg" variant="outline" onClick={close}>
                  {t('setup.cancel')}
                </Button>
              </div>
            </div>
          )}
        </SheetContent>
      </Sheet>
    </SectionCard>
  )
}
