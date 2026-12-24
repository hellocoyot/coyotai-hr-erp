import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { clock, describeShift } from './shiftValues'
import { useShifts } from './useShifts'

/** Choose a shift (or the branch's default) from a date. Used for one person here and for several at once. */
export function ShiftChoice({ people, close }: { people: string[]; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const shifts = useShifts()
  const [shiftId, setShiftId] = useState('')
  const [from, setFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [problem, setProblem] = useState('')
  const [results, setResults] = useState<{ employeeId: string; done: boolean; code?: string | null }[] | null>(null)
  const save = useMutation({
    mutationFn: async () => {
      if (people.length === 1) {
        const { error, response } = await api.PUT('/api/v1/employees/{employeeId}/shifts', { params: { path: { employeeId: people[0] } }, body: { shiftId: shiftId || undefined, validFrom: from } })
        if (!response.ok) throw new Error(errorCode(error))
        return null
      }
      const { data, error, response } = await api.POST('/api/v1/shifts/assign', { body: { employeeIds: people, shiftId: shiftId || undefined, validFrom: from } })
      if (!data) throw new Error(errorCode(error) || String(response.status))
      return data
    },
    onSuccess: async (data) => {
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      toast.success(t('time.assign.saved'))
      if (data) setResults(data)
      else close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    if (!/^\d{4}-\d{2}-\d{2}$/.test(from)) return setProblem(t('error.shift.date'))
    setProblem('')
    save.mutate()
  }
  if (results) {
    const failed = results.filter((r) => !r.done)
    return (
      <div className="flex flex-col gap-3 px-5 pb-6">
        <p role="status">{t('time.assign.summary', { done: results.length - failed.length, failed: failed.length })}</p>
        {failed.length > 0 && (
          <ul className="divide-y rounded-lg border text-sm">
            {failed.map((r) => (
              <li key={r.employeeId} className="px-3 py-2">
                {t(`time.assign.reasons.${r.code ?? 'failed'}`, t(`error.${r.code}`, t('time.assign.reasons.failed')))}
              </li>
            ))}
          </ul>
        )}
        <PlainButton onClick={close}>{t('employees.signIn.bulk.close')}</PlainButton>
      </div>
    )
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      {people.length > 1 && <p className="text-sm text-muted-foreground">{t('time.assign.people', { count: people.length })}</p>}
      <SelectField label={t('time.assign.shift')} value={shiftId} onChange={(e) => setShiftId(e.target.value)}>
        <option value="">{t('time.assign.branchDefault')}</option>
        {(shifts.data ?? []).filter((s) => s.active).map((s) => (
          <option key={s.id} value={s.id}>
            {s.name} ({describeShift(t, s)})
          </option>
        ))}
      </SelectField>
      <Field label={`${t('time.assign.from')} *`} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
      <p className="-mt-3 text-sm text-muted-foreground">{t('time.assign.fromHint')}</p>
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || t(`error.${save.error?.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </form>
  )
}

/** The Shift card on an employee's Job tab: today's shift, where it comes from, the history, and a button for HR. */
export function ShiftCard({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const [editing, setEditing] = useState(false)
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const shift = useQuery({
    queryKey: ['employees', employeeId, 'shifts'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{employeeId}/shifts', { params: { path: { employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const queryClient = useQueryClient()
  if (shift.isPending) return <Skeleton className="h-24 w-full" />
  // A person who may see the job but not shifts simply gets no card.
  if (shift.isError) return null
  const { current, source, history, canAssign } = shift.data
  return (
    <Card className="gap-4 p-5">
      <div className="-mx-5 -mt-5 flex flex-wrap items-center justify-between gap-2 border-b px-5 py-4">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('time.card.title')}</h2>
          <p className="text-sm text-muted-foreground">{t(`time.card.source.${source}`)}</p>
        </div>
        {canAssign && (
          <PlainButton onClick={() => setEditing(true)}>
            <Pencil />
            {t('time.card.change')}
          </PlainButton>
        )}
      </div>
      <p>{current ? `${current.name} · ${current.flexible ? t('time.shifts.windowLine', { times: `${clock(current.startTime)}–${clock(current.endTime)}` }) : `${clock(current.startTime)}–${clock(current.endTime)}`}` : <span className="text-muted-foreground">{t('time.card.none')}</span>}</p>
      {history.length > 0 && (
        <div>
          <h3 className="text-sm text-muted-foreground">{t('time.card.history')}</h3>
          <ul className="text-sm">
            {[...history].reverse().map((h) => (
              <li key={h.validFrom}>
                {t('time.card.line', { date: formatDate(h.validFrom, dateFormat), shift: h.shiftName ?? t('time.assign.branchDefault') })}
              </li>
            ))}
          </ul>
        </div>
      )}
      <Sheet open={editing} onOpenChange={setEditing}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.card.changeTitle', { name })}</SheetTitle>
          </SheetHeader>
          {editing && (
            <ShiftChoice
              people={[employeeId]}
              close={() => {
                setEditing(false)
                void queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'shifts'] })
              }}
            />
          )}
        </SheetContent>
      </Sheet>
    </Card>
  )
}

/** For the Employees list: give the ticked people a shift. */
export function BulkShift({ selected, clearSelection }: { selected: string[]; clearSelection: () => void }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  return (
    <>
      <PlainButton variant="outline" disabled={selected.length === 0} onClick={() => setOpen(true)}>
        {t('time.assign.bulk', { count: selected.length })}
      </PlainButton>
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.assign.bulkTitle')}</SheetTitle>
          </SheetHeader>
          {open && (
            <ShiftChoice
              people={selected}
              close={() => {
                setOpen(false)
                clearSelection()
              }}
            />
          )}
        </SheetContent>
      </Sheet>
    </>
  )
}
