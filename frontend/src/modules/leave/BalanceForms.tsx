import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { Field, SelectField, TextareaField } from '../../components/Form'
import { useCompanySettings } from '../company/useCompanySettings'
import { Refused } from './leaveValues'
import { problemText, reasonOk, typedDays, type HrKind } from './myLeaveValues'
import { useRefreshTeamLeave } from './useTeamLeave'

type Props = { employeeId: string; kind: HrKind; back: () => void }

/** Saves one change of a balance and says how it went. */
function useBalanceChange(message: string, done: () => void) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const refresh = useRefreshTeamLeave()
  const [problem, setProblem] = useState('')
  const save = useMutation({
    mutationFn: async (work: () => Promise<{ error?: unknown; response: Response }>) => {
      const { error, response } = await work()
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await refresh()
      toast.success(t(message))
      done()
    },
    onError: (error) => setProblem(problemText(t, error.message, error instanceof Refused ? error.items : [], format, true)),
  })
  const run = (found: string, work: () => Promise<{ error?: unknown; response: Response }>) => {
    setProblem(found && t(found))
    if (!found) save.mutate(work)
  }
  return { problem, busy: save.isPending, run }
}

function Buttons({ problem, busy, save, back }: { problem: string; busy: boolean; save: string; back: () => void }) {
  const { t } = useTranslation()
  return (
    <>
      {problem && (
        <p role="alert" className="font-medium text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={busy}>
          {save}
        </Button>
        <Button type="button" variant="outline" onClick={back}>
          {t('leave.mine.back')}
        </Button>
      </div>
    </>
  )
}

const formClass = 'mx-5 mb-6 flex flex-col gap-4 rounded-xl border p-4 text-sm'

/** Adds days to a balance or takes some away, with the reason. */
export function AdjustForm({ employeeId, kind, back }: Props) {
  const { t } = useTranslation()
  // A comp off is given for a day worked, in its own form.
  const onlyTake = !!kind.kind.earned
  const [way, setWay] = useState<'add' | 'take'>(onlyTake ? 'take' : 'add')
  const [days, setDays] = useState('')
  const [reason, setReason] = useState('')
  const change = useBalanceChange('leave.hr.balanceSaved', back)
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const number = typedDays(days)
    change.run(!number || number < 0 ? 'error.leave.balance-days' : reasonOk(reason) ? '' : 'error.leave.reason', () =>
      api.POST('/api/v1/employees/{employeeId}/leave/adjustments', {
        params: { path: { employeeId } },
        body: { leaveTypeId: kind.kind.typeId, days: way === 'add' ? number! : -number!, reason: reason.trim() },
      }),
    )
  }
  return (
    <form noValidate className={formClass} onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t(onlyTake ? 'leave.hr.take' : 'leave.hr.adjust')}</h3>
        <p className="text-muted-foreground">{t(onlyTake ? 'leave.hr.takeAbout' : 'leave.hr.adjustAbout')}</p>
      </div>
      <div className="grid grid-cols-2 gap-3">
        {!onlyTake && <SelectField label={t('leave.hr.way')} value={way} onChange={(e) => setWay(e.target.value as 'add' | 'take')}>
          <option value="add">{t('leave.hr.add')}</option>
          <option value="take">{t('leave.hr.take')}</option>
        </SelectField>}
        <Field label={t('leave.mine.days')} inputMode="decimal" value={days} onChange={(e) => setDays(e.target.value)} />
      </div>
      <TextareaField label={t('leave.mine.reason')} rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      <Buttons problem={change.problem} busy={change.busy} save={t('leave.hr.save')} back={back} />
    </form>
  )
}

/** Gives a comp off for a day worked that is not in the app. */
export function CompOffForm({ employeeId, kind, back }: Props) {
  const { t } = useTranslation()
  const [worked, setWorked] = useState('')
  const [days, setDays] = useState('1')
  const [until, setUntil] = useState('')
  const [reason, setReason] = useState('')
  const change = useBalanceChange('leave.hr.caseSaved', back)
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    change.run(!worked ? 'error.leave.comp-off-worked' : reasonOk(reason) ? '' : 'error.leave.reason', () =>
      api.POST('/api/v1/employees/{employeeId}/leave/comp-off', {
        params: { path: { employeeId } },
        body: { leaveTypeId: kind.kind.typeId, worked, days: Number(days), until: until || undefined, reason: reason.trim() },
      }),
    )
  }
  return (
    <form noValidate className={formClass} onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t('leave.hr.giveCompOff')}</h3>
        <p className="text-muted-foreground">{t('leave.hr.compOffAbout')}</p>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('leave.hr.worked')} type="date" value={worked} onChange={(e) => setWorked(e.target.value)} />
        <SelectField label={t('leave.hr.howMuch')} value={days} onChange={(e) => setDays(e.target.value)}>
          <option value="1">{t('leave.mine.part.FULL')}</option>
          <option value="0.5">{t('leave.hr.halfDay')}</option>
        </SelectField>
      </div>
      <div>
        <Field label={t('leave.hr.useUntil')} type="date" value={until} onChange={(e) => setUntil(e.target.value)} />
        <p className="mt-1 text-xs text-muted-foreground">{t('leave.hr.useUntilHint')}</p>
      </div>
      <TextareaField label={t('leave.mine.reason')} rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      <Buttons problem={change.problem} busy={change.busy} save={t('leave.hr.giveCaseSave')} back={back} />
    </form>
  )
}

/** Gives the days of one maternity or paternity case. */
export function CaseForm({ employeeId, kind, back }: Props) {
  const { t } = useTranslation()
  const [days, setDays] = useState(kind.caseDays ? String(kind.caseDays) : '')
  const [from, setFrom] = useState('')
  const [reason, setReason] = useState('')
  const change = useBalanceChange('leave.hr.caseSaved', back)
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const number = typedDays(days)
    change.run(!number || number < 0 ? 'error.leave.balance-days' : !from ? 'error.leave.case-date' : reasonOk(reason) ? '' : 'error.leave.reason', () =>
      api.POST('/api/v1/employees/{employeeId}/leave/cases', {
        params: { path: { employeeId } },
        body: { leaveTypeId: kind.kind.typeId, days: number!, from, reason: reason.trim() },
      }),
    )
  }
  return (
    <form noValidate className={formClass} onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t('leave.hr.giveCase')}</h3>
        <p className="text-muted-foreground">{t('leave.hr.caseAbout')}</p>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('leave.mine.days')} inputMode="decimal" value={days} onChange={(e) => setDays(e.target.value)} />
        <Field label={t('leave.hr.caseFrom')} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
      </div>
      <TextareaField label={t('leave.mine.reason')} rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
      <Buttons problem={change.problem} busy={change.busy} save={t('leave.hr.giveCaseSave')} back={back} />
    </form>
  )
}

/** What the person had left when the company began to use the app. */
export function OpeningForm({ employeeId, kind, back }: Props) {
  const { t } = useTranslation()
  const [date, setDate] = useState(kind.openingDate ?? '')
  const [days, setDays] = useState(kind.openingDays === undefined || kind.openingDays === null ? '' : String(kind.openingDays))
  const change = useBalanceChange('leave.hr.openingSaved', back)
  const params = { params: { path: { employeeId, typeId: kind.kind.typeId } } }
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const number = typedDays(days)
    change.run(!date ? 'leave.hr.openingNeedsDate' : number === undefined ? 'error.leave.balance-days' : '', () =>
      api.PUT('/api/v1/employees/{employeeId}/leave/openings/{typeId}', { ...params, body: { date, days: number! } }),
    )
  }
  return (
    <form noValidate className={formClass} onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t('leave.hr.opening')}</h3>
        <p className="text-muted-foreground">{t('leave.hr.openingAbout')}</p>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('leave.hr.openingDate')} type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        <Field label={t('leave.hr.openingDays')} inputMode="decimal" value={days} onChange={(e) => setDays(e.target.value)} />
      </div>
      <Buttons problem={change.problem} busy={change.busy} save={t('leave.hr.save')} back={back} />
      {kind.openingDate && (
        <Button type="button" variant="ghost" className="self-start" disabled={change.busy} onClick={() => change.run('', () => api.DELETE('/api/v1/employees/{employeeId}/leave/openings/{typeId}', params))}>
          {t('leave.hr.openingRemove')}
        </Button>
      )}
    </form>
  )
}

/** How many days the person wants paid out at the end of the leave year. */
export function PayoutForm({ employeeId, kind, back }: Props) {
  const { t } = useTranslation()
  const [days, setDays] = useState(kind.yearEnd?.wish ? String(kind.yearEnd.wish) : '')
  const change = useBalanceChange('leave.end.wishSaved', back)
  const save = (number: number | undefined) =>
    api.PUT('/api/v1/employees/{employeeId}/leave/payouts/{typeId}', {
      params: { path: { employeeId, typeId: kind.kind.typeId } },
      body: { yearStart: kind.yearEnd!.yearStart, days: number },
    })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const number = typedDays(days)
    change.run(!number || number < 0 ? 'error.leave.balance-days' : '', () => save(number))
  }
  return (
    <form noValidate className={formClass} onSubmit={submit}>
      <div>
        <h3 className="font-semibold">{t('leave.end.payOut')}</h3>
        <p className="text-muted-foreground">{t('leave.end.payOutAbout')}</p>
      </div>
      <Field label={t('leave.mine.days')} inputMode="decimal" value={days} onChange={(e) => setDays(e.target.value)} />
      <Buttons problem={change.problem} busy={change.busy} save={t('leave.hr.save')} back={back} />
      {kind.yearEnd?.wish != null && (
        <Button type="button" variant="ghost" className="self-start" disabled={change.busy} onClick={() => change.run('', () => save(undefined))}>
          {t('leave.end.wishRemove')}
        </Button>
      )}
    </form>
  )
}
