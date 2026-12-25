import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarOff, Fingerprint, type LucideIcon, Pencil } from 'lucide-react'
import { type ReactNode, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, CheckField, Field, SelectField } from '../../components/Form'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import type { FormValues } from '../organization/RecordPanel'
import { WeeklyOffFields } from '../organization/WeeklyOffFields'
import { formToOffs, offsText, offsToForm } from '../organization/weeklyOffs'

type Time = components['schemas']['PersonWorkingTime']

/** On an employee's Job tab: their weekly offs (their own or the branch's) and whether they need to punch, each with its history. */
export function PersonalTimeCards({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const time = useQuery({
    queryKey: ['employees', employeeId, 'working-time'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{employeeId}/working-time', { params: { path: { employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  // As with the shift: whoever may not see it simply gets no card.
  if (!time.isSuccess) return null
  const { weeklyOffs, ownWeeklyOffs, weeklyOffHistory, punchNeeded, punchingHistory, canChange } = time.data
  const since = (date: string, what: string) => t('time.card.line', { date: formatDate(date, dateFormat), shift: what })
  return (
    <>
      <PersonalCard
        icon={CalendarOff}
        title={t('time.own.offs.title')}
        about={t(ownWeeklyOffs ? 'time.own.offs.own' : 'time.own.offs.branch')}
        value={offsText(t, weeklyOffs)}
        history={weeklyOffHistory.map((h) => since(h.validFrom, h.own ? offsText(t, h.weeklyOffs) : t('time.own.offs.branch')))}
        change={canChange && t('time.own.offs.change')}
        sheetTitle={t('time.own.offs.changeTitle', { name })}
        form={(close) => <WeeklyOffsForm employeeId={employeeId} time={time.data} close={close} />}
      />
      <PersonalCard
        icon={Fingerprint}
        title={t('time.own.punch.title')}
        about={t(punchNeeded ? 'time.own.punch.neededAbout' : 'time.own.punch.freeAbout')}
        value={t(punchNeeded ? 'time.own.punch.needed' : 'time.own.punch.free')}
        history={punchingHistory.map((h) => since(h.validFrom, t(h.punchNeeded ? 'time.own.punch.needed' : 'time.own.punch.free')))}
        change={canChange && t('time.own.punch.change')}
        sheetTitle={t('time.own.punch.changeTitle', { name })}
        form={(close) => <PunchingForm employeeId={employeeId} time={time.data} close={close} />}
      />
    </>
  )
}

function PersonalCard({ icon, title, about, value, history, change, sheetTitle, form }: { icon: LucideIcon; title: string; about: string; value: string; history: string[]; change: string | false; sheetTitle: string; form: (close: () => void) => ReactNode }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  return (
    <SectionCard
      icon={icon}
      title={title}
      about={about}
      action={
        change && (
          <PlainButton variant="outline" onClick={() => setOpen(true)}>
            <Pencil aria-hidden />
            {change}
          </PlainButton>
        )
      }
    >
      <p className="text-lg leading-snug font-semibold">{value}</p>
      {history.length > 0 && (
        <div className="border-t pt-4 text-sm">
          <h3 className="text-muted-foreground">{t('time.own.history')}</h3>
          <ul className="mt-1 flex flex-col gap-1">
            {[...history].reverse().map((line) => (
              <li key={line}>{line}</li>
            ))}
          </ul>
        </div>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{sheetTitle}</SheetTitle>
          </SheetHeader>
          {open && form(() => setOpen(false))}
        </SheetContent>
      </Sheet>
    </SectionCard>
  )
}

/** Sends one change that counts from a date, then shows the person and their days again. */
function useChange(send: (from: string) => Promise<{ error?: unknown; response: Response }>, close: () => void) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [from, setFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [problem, setProblem] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await send(from)
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      toast.success(t('time.attendance.hr.saved'))
      close()
      await Promise.all([queryClient.invalidateQueries({ queryKey: ['employees'] }), queryClient.invalidateQueries({ queryKey: ['attendance'] })])
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.check'))),
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    if (!/^\d{4}-\d{2}-\d{2}$/.test(from)) return setProblem(t('error.shift.date'))
    setProblem('')
    save.mutate()
  }
  const rest = (
    <>
      <Field label={`${t('time.assign.from')} *`} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
      <p className="-mt-3 text-sm text-muted-foreground">{t('time.own.fromHint')}</p>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </>
  )
  return { submit, rest }
}

function WeeklyOffsForm({ employeeId, time, close }: { employeeId: string; time: Time; close: () => void }) {
  const { t } = useTranslation()
  const [own, setOwn] = useState(true)
  const form = useForm<FormValues>({ defaultValues: offsToForm(time.weeklyOffs) })
  const { submit, rest } = useChange(
    (validFrom) =>
      api.PUT('/api/v1/employees/{employeeId}/working-time/weekly-offs', {
        params: { path: { employeeId } },
        body: { weeklyOffs: own ? formToOffs(form.getValues() as Record<string, string>) : undefined, validFrom },
      }),
    close,
  )
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <SelectField label={t('time.own.offs.which')} value={own ? 'own' : 'branch'} onChange={(e) => setOwn(e.target.value === 'own')}>
        <option value="own">{t('time.own.offs.own')}</option>
        <option value="branch">{t('time.own.offs.branch')}</option>
      </SelectField>
      {own && <WeeklyOffFields form={form} />}
      {rest}
    </form>
  )
}

function PunchingForm({ employeeId, time, close }: { employeeId: string; time: Time; close: () => void }) {
  const { t } = useTranslation()
  const [free, setFree] = useState(!time.punchNeeded)
  const { submit, rest } = useChange(
    (validFrom) => api.PUT('/api/v1/employees/{employeeId}/working-time/punching', { params: { path: { employeeId } }, body: { punchNeeded: !free, validFrom } }),
    close,
  )
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <CheckField label={t('time.own.punch.free')} hint={t('time.own.punch.hint')} checked={free} onChange={(e) => setFree(e.target.checked)} />
      {rest}
    </form>
  )
}
