import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { UserRoundX } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useCan } from '../tenancy/useCompanies'
import { describeShift } from './shiftValues'
import { useShifts } from './useShifts'

type Person = components['schemas']['PersonWithoutShift']
const MOST_AT_ONCE = 200

/** People → Attendance: the people without a shift, and giving one or many of them a shift. Shows nothing when all have one. */
export function NoShiftButton() {
  const { t } = useTranslation()
  const canAssign = useCan('attendance.assign')
  const [params, setParams] = useSearchParams()
  const people = useQuery({
    queryKey: ['attendance', 'no-shift'],
    enabled: canAssign,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/no-shift')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const open = params.has('noShift')
  if (!canAssign || !people.data || (people.data.length === 0 && !open)) return null
  return (
    <>
      <Button variant="outline" onClick={() => setParams({ noShift: '1' })}>
        <UserRoundX aria-hidden className="text-warning" />
        {t('time.noShift.button', { count: people.data.length })}
      </Button>
      <Sheet open={open} onOpenChange={(next) => !next && setParams({}, { replace: true })}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.noShift.title')}</SheetTitle>
          </SheetHeader>
          {people.data.length === 0 ? <p className="px-5 text-sm">{t('time.noShift.none')}</p> : <GiveShift people={people.data} />}
        </SheetContent>
      </Sheet>
    </>
  )
}

function GiveShift({ people }: { people: Person[] }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const shifts = useShifts()
  const [ticked, setTicked] = useState<string[]>([])
  const [shiftId, setShiftId] = useState('')
  const [from, setFrom] = useState('')
  const [problem, setProblem] = useState('')
  const [failed, setFailed] = useState<{ name: string; text: string }[]>([])
  const chosen = people.filter((p) => ticked.includes(p.employeeId))
  const save = useMutation({
    mutationFn: async () => {
      // Without a date everyone gets the shift from their own first day without one, so no earlier day of anyone changes.
      const byDate = new Map<string, string[]>()
      for (const p of chosen) byDate.set(from || p.since, [...(byDate.get(from || p.since) ?? []), p.employeeId])
      const results: components['schemas']['AssignResult'][] = []
      for (const [validFrom, ids] of byDate) {
        for (let i = 0; i < ids.length; i += MOST_AT_ONCE) {
          const { data, error, response } = await api.POST('/api/v1/shifts/assign', { body: { employeeIds: ids.slice(i, i + MOST_AT_ONCE), shiftId, validFrom } })
          if (!data) throw new Error(errorCode(error) || String(response.status))
          results.push(...data)
        }
      }
      return results
    },
    onSuccess: (results) => {
      const bad = results.filter((r) => !r.done)
      setFailed(bad.map((r) => ({ name: people.find((p) => p.employeeId === r.employeeId)?.employeeName ?? '', text: t(`time.assign.reasons.${r.code ?? 'failed'}`, t(`error.${r.code}`, t('time.assign.reasons.failed'))) })))
      setTicked(bad.map((r) => r.employeeId))
      if (results.length > bad.length) toast.success(t('time.noShift.done', { count: results.length - bad.length }))
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.check'))),
    onSettled: () => Promise.all([['attendance'], ['employees'], ['attendance-months']].map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    setFailed([])
    const missing = chosen.length === 0 ? t('time.noShift.choosePeople') : !shiftId ? t('time.noShift.chooseShift') : ''
    setProblem(missing)
    if (!missing) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <p className="-mt-2 text-sm text-muted-foreground">{t('time.noShift.about')}</p>
      <fieldset className="rounded-lg border text-sm">
        <legend className="sr-only">{t('time.noShift.title')}</legend>
        <label className="flex items-center gap-3 border-b bg-muted/60 px-3.5 py-2.5 font-medium">
          <input type="checkbox" checked={chosen.length === people.length} onChange={(e) => { setTicked(e.target.checked ? people.map((p) => p.employeeId) : []); setProblem('') }} />
          {t('time.noShift.all', { count: people.length })}
        </label>
        <ul className="max-h-80 divide-y overflow-y-auto">
          {people.map((p) => (
            <li key={p.employeeId}>
              <label className="flex items-start gap-3 px-3.5 py-2.5">
                <input
                  type="checkbox"
                  className="mt-0.5"
                  checked={ticked.includes(p.employeeId)}
                  onChange={(e) => { setTicked(e.target.checked ? [...ticked, p.employeeId] : ticked.filter((id) => id !== p.employeeId)); setProblem('') }}
                />
                <span className="min-w-0">
                  <span className="block font-medium break-words">{`${p.employeeName} (${p.employeeNumber})`}</span>
                  <span className="block text-muted-foreground">
                    {t('time.noShift.since', { date: formatDate(p.since, dateFormat) })}
                    {p.days > 0 && ` · ${t('time.noShift.days', { count: p.days })}`}
                  </span>
                </span>
              </label>
            </li>
          ))}
        </ul>
      </fieldset>
      <SelectField label={`${t('time.assign.shift')} *`} value={shiftId} onChange={(e) => { setShiftId(e.target.value); setProblem('') }}>
        <option value="">{t('time.extra.chooseShift')}</option>
        {(shifts.data ?? []).filter((s) => s.active).map((s) => (
          <option key={s.id} value={s.id}>
            {s.name} ({describeShift(t, s)})
          </option>
        ))}
      </SelectField>
      <div className="flex flex-col gap-1.5">
        <Field label={t('time.noShift.from')} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        <p className="text-sm text-muted-foreground">{t('time.noShift.fromHint')}</p>
      </div>
      {(problem || failed.length > 0) && (
        <div role="alert" className="text-sm text-destructive">
          {problem}
          {failed.map((f, i) => (
            <p key={i}>{`${f.name}: ${f.text}`}</p>
          ))}
        </div>
      )}
      <Button type="submit" size="lg" disabled={save.isPending}>
        {t('time.noShift.give')}
      </Button>
    </form>
  )
}
