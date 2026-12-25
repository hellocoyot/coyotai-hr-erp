import { useMutation, useQueryClient } from '@tanstack/react-query'
import { CalendarPlus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api, errorCode } from '../../api/client'
import { Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonSearch } from '../employee/PersonSearch'
import { type ExtraShift, extraName, extraText, useExtraShifts } from './extraShifts'
import { todayText } from './punchValues'

/**
 * People → Attendance, "Extra shifts": add one for a person before or after the work, and see and remove the ones there
 * are, latest first. Shows nothing while the company does not use extra shifts.
 */
export function ExtraShiftsButton() {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const extras = useExtraShifts()
  if (!extras.data || (!extras.data.enabled && extras.data.items.length === 0)) return null
  return (
    <>
      <Button variant="outline" onClick={() => setOpen(true)}>
        <CalendarPlus aria-hidden />
        {t('time.extra.title')}
      </Button>
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-lg" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.extra.title')}</SheetTitle>
          </SheetHeader>
          <div className="flex flex-col gap-6 px-5 pb-6">
            <p className="-mt-2 text-sm text-muted-foreground">{t('time.extra.about')}</p>
            {extras.data.canAdd && <AddForm shifts={extras.data.shifts} />}
            <section>
              <h3 className="font-semibold">{t('time.extra.list')}</h3>
              {extras.data.items.length === 0 && <p className="mt-1 text-sm text-muted-foreground">{t('time.extra.none')}</p>}
              <ul className="mt-1 divide-y">
                {extras.data.items.map((extra) => (
                  <Line key={extra.id} extra={extra} canRemove={extras.data.canAdd} />
                ))}
              </ul>
            </section>
          </div>
        </SheetContent>
      </Sheet>
    </>
  )
}

function useSaved() {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: ['attendance'] })
}

function AddForm({ shifts }: { shifts: ExtraShift['shift'][] }) {
  const { t } = useTranslation()
  const timeFormat = useCompanySettings().data?.timeFormat ?? 'H24'
  const saved = useSaved()
  const [person, setPerson] = useState({ id: '', label: '' })
  const [date, setDate] = useState(() => todayText(new Date()))
  const [shiftId, setShiftId] = useState('')
  const [note, setNote] = useState('')
  const [problem, setProblem] = useState('')
  const add = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/attendance/extra-shifts', { body: { employeeId: person.id, date, shiftId, note: note.trim() || undefined } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      toast.success(t('time.extra.added'))
      setPerson({ id: '', label: '' })
      setNote('')
      await saved()
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.check'))),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const missing = !person.id ? 'extra.person' : !date ? 'extra.date' : !shiftId ? 'extra.shift' : ''
    setProblem(missing && t(`error.${missing}`))
    if (!missing) add.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-4 rounded-lg border bg-muted/40 p-4" onSubmit={submit}>
      <PersonSearch label={`${t('time.punch.hr.person')} *`} value={person.id} valueLabel={person.label} onChange={(id, label) => { setPerson({ id, label }); setProblem('') }} />
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={`${t('time.extra.date')} *`} type="date" value={date} onChange={(e) => { setDate(e.target.value); setProblem('') }} />
        <SelectField label={`${t('time.extra.shift')} *`} value={shiftId} onChange={(e) => { setShiftId(e.target.value); setProblem('') }}>
          <option value="">{t('time.extra.choose')}</option>
          {shifts.map((s) => (
            <option key={s.id} value={s.id}>
              {extraName(t, s, timeFormat)}
            </option>
          ))}
        </SelectField>
      </div>
      <Field label={t('time.extra.note')} maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button type="submit" disabled={add.isPending}>
        {t('time.extra.add')}
      </Button>
    </form>
  )
}

function Line({ extra, canRemove }: { extra: ExtraShift; canRemove: boolean }) {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  const saved = useSaved()
  const [sure, setSure] = useState(false)
  const remove = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/attendance/extra-shifts/{id}/remove', { params: { path: { id: extra.id } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      toast.success(t('time.extra.removed'))
      await saved()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  return (
    <li className="flex flex-col gap-1.5 py-3 text-sm">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-medium break-words">{extra.employeeName}</p>
          <p className="text-muted-foreground">
            {formatDate(extra.date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')} · {extraName(t, extra.shift, settings?.timeFormat ?? 'H24')}
          </p>
          {extra.note && <p className="break-words text-muted-foreground">{extra.note}</p>}
        </div>
        {canRemove && !sure && (
          <Button size="sm" variant="ghost" aria-label={t('time.extra.removeOf', { name: extra.employeeName })} onClick={() => setSure(true)}>
            {t('time.extra.remove')}
          </Button>
        )}
      </div>
      <Badge className="whitespace-normal" variant={extra.approvalStatus === 'PENDING' ? 'warning' : extra.state === 'MISSING_PUNCH' ? 'destructive' : 'outline'}>
        {extraText(t, extra)}
      </Badge>
      {sure && (
        <div className="flex flex-wrap items-center gap-2 pt-1">
          <p className="basis-full">{t('time.extra.sure')}</p>
          <Button size="sm" variant="destructive" disabled={remove.isPending} onClick={() => remove.mutate()}>
            {t('time.extra.remove')}
          </Button>
          <Button size="sm" variant="outline" onClick={() => setSure(false)}>
            {t('setup.cancel')}
          </Button>
        </div>
      )}
    </li>
  )
}
