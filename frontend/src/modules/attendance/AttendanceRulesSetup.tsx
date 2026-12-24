import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Lock, LockOpen } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { useCan } from '../tenancy/useCompanies'
import { minutesOfHours } from './shiftValues'

type Rules = components['schemas']['AttendanceRulesView']
type Month = components['schemas']['AttendanceMonth']

/** Setup → Attendance rules: overtime, the missing-punch alerts, and locking finished months. */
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
  const [off, setOff] = useState(String(rules.overtimeRateOffDay))
  const [alertIn, setAlertIn] = useState(String(rules.missingInAlertMinutes))
  const [alertOut, setAlertOut] = useState(String(rules.missingOutAlertMinutes))
  const [requests, setRequests] = useState(String(rules.correctionMonthlyLimit))
  const [weekly, setWeekly] = useState(rules.weeklyOffReward)
  const [holiday, setHoliday] = useState(rules.holidayReward)
  const [offApproval, setOffApproval] = useState(rules.offDayNeedsApproval)
  const [problem, setProblem] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const limitMinutes = minutesOfHours(limit)
      const whole = (text: string) => (/^\d+$/.test(text.trim()) ? Number(text.trim()) : NaN)
      const rate = (text: string) => Number(text.trim().replace(',', '.'))
      if (limitMinutes === null || Number.isNaN(whole(min)) || Number.isNaN(whole(alertIn)) || Number.isNaN(whole(alertOut)) || Number.isNaN(whole(requests)) || !(rate(working) >= 1) || !(rate(off) >= 1)) {
        throw new Error('rules.check')
      }
      const { error, response } = await api.PUT('/api/v1/attendance/rules', {
        body: {
          overtimeMinMinutes: whole(min),
          overtimeDailyLimitMinutes: limitMinutes,
          overtimeNeedsApproval: approval,
          overtimeRateWorking: rate(working),
          overtimeRateOffDay: rate(off),
          missingInAlertMinutes: whole(alertIn),
          missingOutAlertMinutes: whole(alertOut),
          version: rules.version,
          correctionMonthlyLimit: whole(requests),
          weeklyOffReward: weekly,
          holidayReward: holiday,
          offDayNeedsApproval: offApproval,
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
    <Card className="gap-4 p-5">
      <h2 className="font-semibold">{t('time.attendance.rules.overtimeTitle')}</h2>
      <p className="text-sm text-muted-foreground">{t('time.attendance.rules.overtimeAbout')}</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={t('time.attendance.rules.min')} type="number" inputMode="numeric" min={0} max={600} value={min} onChange={(e) => setMin(e.target.value)} />
        <Field label={t('time.attendance.rules.limit')} type="number" inputMode="decimal" step="0.5" min={0.5} max={16} value={limit} onChange={(e) => setLimit(e.target.value)} />
        <Field label={t('time.attendance.rules.rateWorking')} type="number" inputMode="decimal" step="0.05" min={1} max={5} value={working} onChange={(e) => setWorking(e.target.value)} />
        <Field label={t('time.attendance.rules.rateOff')} type="number" inputMode="decimal" step="0.05" min={1} max={5} value={off} onChange={(e) => setOff(e.target.value)} />
      </div>
      <p className="text-sm text-muted-foreground">{t('time.attendance.rules.rateHint')}</p>
      <label className="flex items-start gap-2 text-sm">
        <input type="checkbox" className="mt-0.5 size-4" checked={approval} onChange={(e) => setApproval(e.target.checked)} />
        <span>
          {t('time.attendance.rules.approval')}
          <span className="block text-muted-foreground">{t('time.attendance.rules.approvalHint')}</span>
        </span>
      </label>
      <h2 className="pt-2 font-semibold">{t('time.attendance.rules.alertsTitle')}</h2>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={t('time.attendance.rules.alertIn')} type="number" inputMode="numeric" min={5} max={480} value={alertIn} onChange={(e) => setAlertIn(e.target.value)} />
        <Field label={t('time.attendance.rules.alertOut')} type="number" inputMode="numeric" min={5} max={480} value={alertOut} onChange={(e) => setAlertOut(e.target.value)} />
      </div>
      <p className="text-sm text-muted-foreground">{t('time.attendance.rules.alertsHint')}</p>
      <h2 className="pt-2 font-semibold">{t('time.attendance.rules.offDayTitle')}</h2>
      <p className="text-sm text-muted-foreground">{t('time.attendance.rules.offDayAbout')}</p>
      <div className="grid gap-3 sm:grid-cols-2">
        {([
          ['weeklyReward', weekly, setWeekly],
          ['holidayReward', holiday, setHoliday],
        ] as const).map(([name, value, change]) => (
          <SelectField key={name} label={t(`time.attendance.rules.${name}`)} value={value} onChange={(e) => change(e.target.value as Rules['holidayReward'])}>
            {(['NONE', 'PAY', 'DAY_OFF'] as const).map((choice) => (
              <option key={choice} value={choice}>
                {t(`time.attendance.rules.choice.${choice}`)}
              </option>
            ))}
          </SelectField>
        ))}
      </div>
      <label className="flex items-start gap-2 text-sm">
        <input type="checkbox" className="mt-0.5 size-4" checked={offApproval} onChange={(e) => setOffApproval(e.target.checked)} />
        <span>
          {t('time.attendance.rules.offApproval')}
          <span className="block text-muted-foreground">{t('time.attendance.rules.offApprovalHint')}</span>
        </span>
      </label>
      <h2 className="pt-2 font-semibold">{t('time.attendance.rules.requestsTitle')}</h2>
      <Field label={t('time.attendance.rules.requestLimit')} type="number" inputMode="numeric" min={0} max={100} value={requests} onChange={(e) => setRequests(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div>
        <Button disabled={save.isPending} onClick={() => save.mutate()}>
          {t('setup.save')}
        </Button>
      </div>
    </Card>
  )
}

function MonthLocks() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [year, setYear] = useState(() => new Date().getFullYear())
  const [unlocking, setUnlocking] = useState<Month>()
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState('')
  const [blockers, setBlockers] = useState<string[]>([])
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
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  const [today] = useState(() => new Date())
  const finished = (monthStart: string) => {
    const [y, m] = monthStart.split('-').map(Number)
    return y < today.getFullYear() || (y === today.getFullYear() && m - 1 < today.getMonth())
  }
  const entities = [...new Set((months.data?.months ?? []).map((m) => m.legalEntityId))]
  return (
    <Card className="gap-4 p-5">
      <h2 className="font-semibold">{t('time.attendance.lock.title')}</h2>
      <p className="text-sm text-muted-foreground">{t('time.attendance.lock.about')}</p>
      <div className="flex items-center gap-2">
        <Button variant="outline" size="sm" onClick={() => setYear(year - 1)}>
          {year - 1}
        </Button>
        <span className="font-medium tabular-nums">{year}</span>
        <Button variant="outline" size="sm" onClick={() => setYear(year + 1)}>
          {year + 1}
        </Button>
      </div>
      {months.isPending && <Skeleton className="h-24 w-full" />}
      {months.isError && <p role="alert">{t('error.unknown')}</p>}
      {months.isSuccess &&
        entities.map((id) => {
          const own = months.data.months.filter((m) => m.legalEntityId === id)
          return (
            <div key={id} className="flex flex-col gap-2">
              <h3 className="font-medium break-words">{own[0].legalEntityName}</h3>
              <ul className="grid gap-2 sm:grid-cols-2">
                {own.map((m) => {
                  const name = new Date(`${m.monthStart}T00:00:00`).toLocaleDateString(undefined, { month: 'long' })
                  return (
                    <li key={m.monthStart} className="flex items-center justify-between gap-2 rounded-md border p-2">
                      <span className="flex items-center gap-2 text-sm">
                        {m.locked ? <Lock aria-hidden className="size-4" /> : <LockOpen aria-hidden className="size-4 text-muted-foreground" />}
                        {name}
                        <span className="sr-only">{t(m.locked ? 'time.attendance.lock.isLocked' : 'time.attendance.lock.isOpen')}</span>
                      </span>
                      {m.locked ? (
                        months.data.canUnlock && (
                          <Button size="sm" variant="outline" onClick={() => { setUnlocking(m); setProblem('') }}>
                            {t('time.attendance.lock.unlock')}
                          </Button>
                        )
                      ) : (
                        <Button size="sm" variant="outline" disabled={!finished(m.monthStart) || change.isPending} onClick={() => change.mutate({ month: m, unlock: false })}>
                          {t('time.attendance.lock.lock')}
                        </Button>
                      )}
                    </li>
                  )
                })}
              </ul>
            </div>
          )
        })}
      {unlocking && (
        <div className="flex flex-col gap-3 rounded-md border p-3">
          <Field label={t('time.attendance.lock.reason', { month: unlocking.monthStart.slice(0, 7), company: unlocking.legalEntityName })} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
          <div className="flex gap-2">
            <Button disabled={change.isPending || reason.trim().length < 5} onClick={() => change.mutate({ month: unlocking, unlock: true })}>
              {t('time.attendance.lock.unlock')}
            </Button>
            <Button variant="outline" onClick={() => setUnlocking(undefined)}>
              {t('setup.cancel')}
            </Button>
          </div>
        </div>
      )}
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
          {blockers.length > 0 && (
            <span className="mt-1 block">
              {blockers.map((item) => (
                <span key={item} className="block">
                  {item}
                </span>
              ))}
            </span>
          )}
        </p>
      )}
    </Card>
  )
}
