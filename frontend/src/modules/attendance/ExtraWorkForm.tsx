import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonSearch } from '../employee/PersonSearch'
import { type ExtraWork, type ExtraWorkKind, planOf, refusal, useExtraWorkChanged } from './extraWork'
import { Refused } from './refusal'
import { todayText } from './punchValues'
import { clock, shiftClock } from './shiftValues'

type Day = components['schemas']['ExtraWorkDay']
type Choice = components['schemas']['ExtraShiftChoice']
type Body = { id?: string; version?: number; employeeId: string; kind: ExtraWorkKind; date: string; shiftId?: string; startTime?: string; endTime?: string; reason?: string }

/**
 * Asking somebody for extra work before it is done, or changing such a request ({@code work}). The day of the person
 * decides which kinds can be asked and offers their usual hours; the server checks everything while it is typed.
 */
export function ExtraWorkForm({ work, extraShifts, shifts, close, done }: { work?: ExtraWork; extraShifts?: boolean; shifts?: Choice[]; close: () => void; done: () => void }) {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  const timeFormat = settings?.timeFormat ?? 'H24'
  const dateFormat = settings?.dateFormat ?? 'DAY_MONTH_YEAR'
  const changed = useExtraWorkChanged()
  const [person, setPerson] = useState({ id: work?.employeeId ?? '', label: '' })
  const [date, setDate] = useState(() => work?.date ?? todayText(new Date()))
  const [picked, setPicked] = useState<ExtraWorkKind>()
  const [shiftId, setShiftId] = useState(work?.shiftId ?? '')
  /** What was typed; until then the usual hours of the day are offered. */
  const [from, setFrom] = useState(work ? work.startsAt.slice(11, 16) : undefined)
  const [to, setTo] = useState(work ? work.endsAt.slice(11, 16) : undefined)
  const [reason, setReason] = useState(work?.reason ?? '')
  const [problem, setProblem] = useState('')

  const day = useQuery({
    queryKey: ['attendance', 'extra-work-day', person.id, date],
    enabled: !!person.id && !!date,
    retry: false,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/attendance/extra-work/day', { params: { query: { employeeId: person.id, date } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const kinds: ExtraWorkKind[] = day.data ? [day.data.kind === 'WORKING' ? 'OVERTIME' : 'DAY_OFF', ...(extraShifts ? (['EXTRA_SHIFT'] as const) : [])] : []
  const kind = work?.kind ?? (picked && kinds.includes(picked) ? picked : kinds[0])
  const isShift = kind === 'EXTRA_SHIFT'
  const offered = usualHours(day.data, kind)
  const startTime = from ?? offered.from
  const endTime = to ?? offered.to
  const complete = !!person.id && !!date && !!kind && (isShift ? !!shiftId : !!startTime && !!endTime)
  const wanted: Body | undefined = complete
    ? { id: work?.id, version: work?.version, employeeId: person.id, kind, date, ...(isShift ? { shiftId } : { startTime, endTime }) }
    : undefined
  const settled = useSettled(JSON.stringify(wanted ?? null))
  const check = useQuery({
    queryKey: ['attendance', 'extra-work-check', settled],
    enabled: settled !== 'null',
    retry: false,
    queryFn: async () => {
      const { data, error } = await api.POST('/api/v1/attendance/extra-work/check', { body: JSON.parse(settled) as Body })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const send = useMutation({
    mutationFn: async (body: Body) => {
      const { error, response } = work
        ? await api.PUT('/api/v1/attendance/extra-work/{id}', { params: { path: { id: work.id } }, body })
        : await api.POST('/api/v1/attendance/extra-work', { body })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      toast.success(t(work ? 'time.extra.changed' : 'time.extra.sent'))
      await changed()
      done()
    },
    onError: (error) => setProblem(refusal(t, error, dateFormat)),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const missing = !person.id ? 'person' : !date ? 'date' : isShift && !shiftId ? 'shift' : !wanted ? 'times' : reason.trim().length < 3 ? 'reason' : ''
    setProblem(day.isError ? refusal(t, day.error, dateFormat) : missing ? t(`error.extra.${missing}`) : '')
    if (!missing && wanted && !day.isError) send.mutate({ ...wanted, reason: reason.trim() })
  }
  // The answer belongs to what is typed now, not to what was typed a moment ago.
  const current = complete && settled === JSON.stringify(wanted)
  const refused = problem || (day.isError ? refusal(t, day.error, dateFormat) : current && check.isError ? refusal(t, check.error, dateFormat) : '')
  const found = current ? check.data : undefined
  const touched = () => setProblem('')
  return (
    <form noValidate className="flex flex-1 flex-col gap-4 px-5 pb-6" onSubmit={submit}>
      <p className="-mt-2 text-sm text-muted-foreground">{t(work ? 'time.extra.changeAbout' : 'time.extra.askAbout')}</p>
      {work ? (
        <p className="text-sm font-semibold">{`${work.employeeName} (${work.employeeNumber})`}</p>
      ) : (
        <PersonSearch
          label={`${t('time.extra.person')} *`}
          value={person.id}
          valueLabel={person.label}
          onChange={(id, label) => {
            setPerson({ id, label })
            // The next person has other hours.
            setFrom(undefined)
            setTo(undefined)
            touched()
          }}
        />
      )}
      <div className="flex flex-col gap-1.5">
        <Field
          label={`${t('time.extra.date')} *`}
          type="date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value)
            if (!work) {
              setFrom(undefined)
              setTo(undefined)
            }
            touched()
          }}
        />
        {day.data && <p className="text-sm text-muted-foreground">{dayText(t, day.data, timeFormat)}</p>}
      </div>
      {!work && kinds.length > 1 && (
        <SelectField label={`${t('time.extra.what')} *`} value={kind} onChange={(e) => { setPicked(e.target.value as ExtraWorkKind); touched() }}>
          {kinds.map((k) => (
            <option key={k} value={k}>
              {t(`time.extra.kind.${k}`)}
            </option>
          ))}
        </SelectField>
      )}
      {!work && kinds.length === 1 && <p className="text-sm font-semibold">{t(`time.extra.kind.${kinds[0]}`)}</p>}
      {isShift && (
        <SelectField label={`${t('time.extra.kind.EXTRA_SHIFT')} *`} value={shiftId} onChange={(e) => { setShiftId(e.target.value); touched() }}>
          <option value="">{t('time.extra.chooseShift')}</option>
          {(shifts ?? []).map((s) => (
            <option key={s.id} value={s.id}>
              {`${s.name}, ${t('time.extra.hours', { from: shiftClock(s.startTime, timeFormat), to: shiftClock(s.endTime, timeFormat) })}`}
            </option>
          ))}
        </SelectField>
      )}
      {kind && !isShift && (
        <div className="grid grid-cols-2 gap-4">
          <Field label={`${t('time.extra.from')} *`} type="time" value={startTime} onChange={(e) => { setFrom(e.target.value); touched() }} />
          <Field label={`${t('time.extra.to')} *`} type="time" value={endTime} onChange={(e) => { setTo(e.target.value); touched() }} />
        </div>
      )}
      <Field label={`${t('time.extra.reason')} *`} maxLength={500} value={reason} onChange={(e) => { setReason(e.target.value); touched() }} />
      {found && (
        <div role="status" className="flex flex-col gap-1.5 rounded-lg border bg-muted/60 px-4 py-3 text-sm">
          <p className="font-medium tabular-nums">{planOf(t, { date, startsAt: found.startsAt, endsAt: found.endsAt }, settings?.dateFormat ?? 'DAY_MONTH_YEAR', timeFormat)}</p>
          {found.benefit && <p>{t('time.extra.willEarn', { benefit: t(`time.extra.benefit.${found.benefit}`) })}</p>}
          {found.warnings.map((w) => (
            <p key={w} className="text-warning">
              {t(`time.extra.warning.${w}`)}
            </p>
          ))}
        </div>
      )}
      {refused && (
        <p role="alert" className="text-sm font-medium text-destructive">
          {refused}
        </p>
      )}
      <div className="mt-auto flex flex-wrap gap-2 pt-2">
        <Button type="submit" size="lg" disabled={send.isPending}>
          {t(work ? 'time.extra.saveChange' : 'time.extra.send')}
        </Button>
        <Button type="button" size="lg" variant="outline" onClick={close}>
          {t('time.extra.back')}
        </Button>
      </div>
    </form>
  )
}

/** Overtime begins when the shift ends; work on a day off has the usual hours. Nothing for flexible hours. */
function usualHours(day: Day | undefined, kind?: ExtraWorkKind) {
  if (kind === 'OVERTIME') return { from: day?.endTime ? clock(day.endTime) : '', to: '' }
  if (kind === 'DAY_OFF') return { from: day?.startTime ? clock(day.startTime) : '', to: day?.endTime ? clock(day.endTime) : '' }
  return { from: '', to: '' }
}

/** "Working day. Shift: Day, 09:00 to 18:00" */
function dayText(t: ReturnType<typeof useTranslation>['t'], day: Day, format: Parameters<typeof shiftClock>[1]) {
  const kind = day.holidayName ? t('time.extra.day.holidayNamed', { name: day.holidayName }) : t(`time.extra.day.${day.halfDayOff ? 'HALF' : day.kind}`)
  const shift = !day.shiftName
    ? t('time.extra.day.noShift')
    : day.startTime && day.endTime
      ? t('time.extra.day.shift', { name: day.shiftName, hours: t('time.extra.hours', { from: shiftClock(day.startTime, format), to: shiftClock(day.endTime, format) }) })
      : t('time.extra.day.flexible', { name: day.shiftName })
  return `${kind} ${shift}`
}
