import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Field, SelectField, TextareaField } from '../../components/Form'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { blockedText, Refused, refusedText } from './refusal'
import { blankCorrection, correctionBody, correctionProblem, dateOfTime, type CorrectionDay, type CorrectionValues, type Effect } from './correctionValues'

/** Ask for a day to be put right: change its punches, or keep them and ask that the day not count against you. */
export function CorrectionForm({ date: start, close }: { date: string; close: () => void }) {
  const { t } = useTranslation()
  const [date, setDate] = useState(start)
  const day = useQuery({
    queryKey: ['me', 'correction-day', date],
    enabled: date !== '',
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/me/corrections/day', { params: { query: { date } } })
      if (!data) throw new Error(errorCode(error))
      return data
    },
  })
  return (
    <div className="flex flex-1 flex-col gap-5 px-5">
      <Field label={t('time.correction.date')} type="date" value={date} onChange={(e) => setDate(e.target.value)} />
      {day.isError && <p role="alert">{t(`error.${day.error.message}`, t('error.unknown'))}</p>}
      {day.data && <DayForm key={`${date}-${day.data.open?.id ?? ''}`} day={day.data} close={close} />}
      {!day.data && (
        <Button variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </Button>
      )}
    </div>
  )
}

function DayForm({ day, close }: { day: CorrectionDay; close: () => void }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const queryClient = useQueryClient()
  const open = day.open
  const [values, setValues] = useState<CorrectionValues>(() =>
    open
      ? {
          date: day.date,
          type: open.type,
          effect: open.effect ?? 'REMOVE_MARKS',
          reason: open.reason,
          add: open.add.map((p) => ({ kind: p.kind ?? 'IN', time: (p.time ?? '').slice(0, 5) })),
          remove: open.remove,
        }
      : blankCorrection(day.date),
  )
  const [problem, setProblem] = useState('')
  const set = <K extends keyof CorrectionValues>(key: K, value: CorrectionValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const done = async (message: string) => {
    await queryClient.invalidateQueries({ queryKey: ['me'] })
    toast.success(t(message))
    close()
  }
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const fail = (error: Error) => setProblem(refusedText(t, error, dateFormat))
  const send = useMutation({
    mutationFn: async () => {
      const body = correctionBody(values)
      const { error, response } = open
        ? await api.PUT('/api/v1/me/corrections/{id}', { params: { path: { id: open.id } }, body })
        : await api.POST('/api/v1/me/corrections', { body })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: () => done('time.correction.sent'),
    onError: fail,
  })
  const withdraw = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/me/corrections/{id}/withdraw', { params: { path: { id: open!.id } } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: () => done('time.correction.withdrawn'),
    onError: fail,
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = correctionProblem(values)
    setProblem(found ? t(found) : '')
    if (!found) send.mutate()
  }
  const clock = (time: string) => formatTime(new Date(`2000-01-01T${time}`), settings.data?.timeFormat ?? 'H24')
  const punchText = (p: { kind: string; time: string }) => `${t(`time.punch.kind.${p.kind}`)} ${clock(p.time)}`
  const newest = [...day.punches].reverse()
  const editable = !day.blocked && (!open || open.status === 'SENT_BACK')
  return (
    <form noValidate className="flex flex-1 flex-col gap-5" onSubmit={submit}>
      {/* Where punches can be ticked, that list already shows them. */}
      {(day.punches.length === 0 || !editable || values.type === 'REGULARIZATION') && (
        <p className="-mt-2 rounded-lg bg-muted px-4 py-3 text-sm font-medium tabular-nums">
          {day.punches.length === 0 ? t('time.correction.noPunches') : newest.map(punchText).join(' · ')}
        </p>
      )}
      {day.blocked && <p role="alert">{blockedText(t, day.blocked, day.startsOn, dateFormat)}</p>}
      {open && <p className="text-sm">{t(`time.correction.status.${open.status}`)}</p>}
      {editable && (
        <>
          <fieldset className="flex flex-col gap-2">
            <legend className="mb-1.5 text-sm font-medium">{t('time.correction.kind')}</legend>
            {(['CORRECTION', 'REGULARIZATION'] as const).map((type) => (
              <label key={type} className="flex items-start gap-3 rounded-lg border px-4 py-3 text-sm font-medium transition-colors has-checked:border-primary has-checked:bg-accent/50 has-disabled:opacity-60">
                <input
                  type="radio"
                  name="correction-type"
                  className="mt-0.5"
                  checked={values.type === type}
                  disabled={type === 'REGULARIZATION' && !day.canRegularize}
                  onChange={() => set('type', type)}
                />
                <span>
                  {t(`time.correction.type.${type}`)}
                  <span className="block font-normal text-muted-foreground">{t(`time.correction.typeHint.${type}`)}</span>
                </span>
              </label>
            ))}
          </fieldset>
          {values.type === 'REGULARIZATION' ? (
            <>
              <SelectField label={t('time.correction.effect')} value={values.effect} onChange={(e) => set('effect', e.target.value as Effect)}>
                {(['REMOVE_MARKS', 'PRESENT', 'HALF_DAY'] as const).map((effect) => (
                  <option key={effect} value={effect}>
                    {t(`time.correction.effects.${effect}`)}
                  </option>
                ))}
              </SelectField>
              {values.effect === 'REMOVE_MARKS' && <p className="-mt-3 text-sm text-muted-foreground">{t('time.correction.approverPicks')}</p>}
            </>
          ) : (
            <>
              {day.punches.length > 0 && (
                <div className="grid gap-x-4 gap-y-2.5 sm:grid-cols-2">
                  {newest.map((p) => (
                    <label key={p.id} className="flex items-center gap-2 text-sm tabular-nums">
                      <input
                        type="checkbox"
                        checked={values.remove.includes(p.id)}
                        onChange={(e) => set('remove', e.target.checked ? [...values.remove, p.id] : values.remove.filter((id) => id !== p.id))}
                      />
                      {t('time.correction.remove', { punch: punchText(p) })}
                    </label>
                  ))}
                </div>
              )}
              {values.add.map((row, i) => {
                const change = (patch: Partial<typeof row>) => set('add', values.add.map((r, j) => (j === i ? { ...r, ...patch } : r)))
                return (
                  <div key={i} className="flex flex-col gap-2 rounded-lg border p-3">
                    <div className="grid grid-cols-2 gap-3">
                      <SelectField label={t('time.punch.hr.kind')} value={row.kind} onChange={(e) => change({ kind: e.target.value as 'IN' | 'OUT' })}>
                        <option value="IN">{t('time.punch.kind.IN')}</option>
                        <option value="OUT">{t('time.punch.kind.OUT')}</option>
                      </SelectField>
                      <div className="flex flex-col gap-1">
                        <Field label={t('time.punch.hr.time')} type="time" value={row.time} onChange={(e) => change({ time: e.target.value })} />
                        {row.time && (
                          <p aria-live="polite" className="text-sm text-muted-foreground">
                            {t('time.correction.onDate', {
                              time: clock(row.time),
                              date: formatDate(dateOfTime(day, row), settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'),
                            })}
                          </p>
                        )}
                      </div>
                    </div>
                    <div>
                      <Button type="button" size="sm" variant="outline" onClick={() => set('add', values.add.filter((_, j) => j !== i))}>
                        <Trash2 aria-hidden />
                        {t('time.correction.dropRow')}
                      </Button>
                    </div>
                  </div>
                )
              })}
              <div>
                <Button type="button" size="sm" variant="outline" onClick={() => set('add', [...values.add, { kind: 'OUT', time: '' }])}>
                  <Plus aria-hidden />
                  {t('time.correction.addPunch')}
                </Button>
              </div>
              <p className="text-sm text-muted-foreground">{t('time.correction.changeHint')}</p>
            </>
          )}
          <TextareaField label={t('time.correction.reason')} maxLength={500} value={values.reason} onChange={(e) => set('reason', e.target.value)} />
        </>
      )}
      {/* Always in sight, however many punches the day has. */}
      <div className="sticky bottom-0 z-10 -mx-5 mt-auto flex flex-wrap gap-2 border-t bg-background px-5 py-4">
        {problem && (
          <p role="alert" className="basis-full text-sm font-medium text-destructive">
            {problem}
          </p>
        )}
        {editable && (
          <Button type="submit" size="lg" className="flex-1" disabled={send.isPending}>
            {t(open ? 'time.correction.sendAgain' : 'time.correction.send')}
          </Button>
        )}
        {open && (
          <Button type="button" size="lg" variant="outline" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>
            {t('time.correction.withdraw')}
          </Button>
        )}
        <Button type="button" size="lg" variant="outline" onClick={close}>
          {t('setup.cancel')}
        </Button>
      </div>
    </form>
  )
}
