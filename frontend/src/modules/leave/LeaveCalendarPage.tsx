import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { currentMonth } from '../attendance/attendanceValues'
import { todayText, weekdayText } from '../attendance/punchValues'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useJobChoices } from '../employee/useJobChoices'
import { useCan } from '../tenancy/useCompanies'
import { monthName, monthWeeks } from './leaveCalendarValues'
import { Refused, refusedText } from './leaveValues'
import { MonthSwitch } from './MonthSwitch'

type Day = components['schemas']['LeaveCalendarDay']
type Away = components['schemas']['LeaveCalendarPerson']
/** So many names fit in a day of the month; the rest is a number. */
const NAMES = 3

/** People → Leave → Calendar: who is away on each day of a month. Tap a day for the list; on a phone the days are a list. */
export function LeaveCalendarPage() {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const seesOthers = useCan('leave.view')
  const choices = useJobChoices()
  const [month, setMonth] = useState(currentMonth)
  const [filter, setFilter] = useState({ team: false, branchId: '', departmentId: '' })
  const [chosen, setChosen] = useState<string>()
  const [open, setOpen] = useState(false)
  const calendar = useQuery({
    queryKey: ['leave-requests', 'calendar', month, filter],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/leave-calendar', {
        params: { query: { month: `${month}-01`, branch: filter.branchId || undefined, department: filter.departmentId || undefined, team: filter.team } },
      })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const today = todayText()
  const days = calendar.data?.days ?? []
  const day = days.find((d) => d.date === chosen)
  const full = (date: string) => `${weekdayText(date)} ${formatDate(date, format)}`
  const show = (date: string) => {
    setChosen(date)
    setOpen(true)
  }
  const inList = days.filter((d) => d.people.length > 0 || d.holiday)
  return (
    <div className="flex flex-col gap-5">
      <Button asChild variant="ghost" size="sm" className="-ms-2.5 -mb-3 self-start text-muted-foreground">
        <Link to="/people/leave">
          <ArrowLeft aria-hidden className="rtl:rotate-180" />
          {t('leave.hr.title')}
        </Link>
      </Button>
      <PageHeader title={t('leave.calendar.title')} description={t('leave.calendar.about')} />
      {seesOthers && (
        <Card className="grid grid-cols-2 items-start gap-3 p-4 sm:p-5 lg:grid-cols-3">
          {calendar.data?.hasTeam && (
            <SelectField label={t('leave.calendar.who')} value={filter.team ? 'team' : ''} onChange={(e) => setFilter((f) => ({ ...f, team: e.target.value === 'team' }))}>
              <option value="">{t('leave.hr.everyone')}</option>
              <option value="team">{t('leave.calendar.team')}</option>
            </SelectField>
          )}
          {choices.isSuccess && (
            <>
              <SelectField label={t('leave.hr.branch')} value={filter.branchId} onChange={(e) => setFilter((f) => ({ ...f, branchId: e.target.value }))}>
                <option value="">{t('leave.hr.allBranches')}</option>
                {choices.data.branches.map((b) => (
                  <option key={b.id} value={b.id}>
                    {b.name}
                  </option>
                ))}
              </SelectField>
              <SelectField label={t('leave.hr.department')} value={filter.departmentId} onChange={(e) => setFilter((f) => ({ ...f, departmentId: e.target.value }))}>
                <option value="">{t('leave.hr.allDepartments')}</option>
                {choices.data.departments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </SelectField>
            </>
          )}
        </Card>
      )}
      <Card className="min-w-0 gap-0 overflow-hidden py-0">
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b px-3 py-3 sm:px-5">
          <MonthSwitch month={month} change={setMonth} />
          {calendar.data?.offsOf && <p className="text-xs text-muted-foreground">{t('leave.calendar.offsOf', { branch: calendar.data.offsOf })}</p>}
        </div>
        {calendar.isPending && (
          <div role="status" aria-label={t('app.loading')} className="p-5">
            <Skeleton className="h-96 w-full" />
          </div>
        )}
        {calendar.isError && (
          <p role="alert" className="p-5">
            {refusedText(t, calendar.error)}
          </p>
        )}
        {calendar.isSuccess && (
          <>
            <div className="p-4 max-sm:hidden">
              <table className="w-full table-fixed border-separate border-spacing-1.5">
                <caption className="sr-only">{monthName(month)}</caption>
                <thead>
                  <tr>
                    {[2, 3, 4, 5, 6, 7, 8].map((d) => (
                      <th key={d} scope="col" className="ps-2 pb-1 text-start text-xs font-medium text-muted-foreground">
                        {weekdayText(`2023-01-0${d}`)}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {monthWeeks(month, days).map((week, i) => (
                    <tr key={i}>
                      {week.map((d, n) => (
                        <td key={n} className="h-px p-0 align-top">
                          {d && <DayBox day={d} name={full(d.date)} today={d.date === today} open={() => show(d.date)} />}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <ul className="divide-y sm:hidden">
              {inList.length === 0 && <li className="px-4 py-8 text-center text-sm text-muted-foreground">{t('leave.calendar.nobodyMonth')}</li>}
              {inList.map((d) => (
                <li key={d.date} className="px-4 py-3 text-sm">
                  <p className="font-semibold tabular-nums">
                    {full(d.date)}{' '}
                    <OffWord day={d} />
                  </p>
                  <People people={d.people} />
                </li>
              ))}
            </ul>
          </>
        )}
      </Card>
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{day ? full(day.date) : t('leave.calendar.title')}</SheetTitle>
          </SheetHeader>
          {day && (
            <div className="px-5 pb-6 text-sm">
              {(day.holiday || day.weeklyOff) && (
                <p className="-mt-3 mb-3">
                  <OffWord day={day} />
                </p>
              )}
              {day.people.length === 0 ? <p className="text-muted-foreground">{t('leave.calendar.nobody')}</p> : <People people={day.people} />}
            </div>
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function OffWord({ day }: { day: Day }) {
  const { t } = useTranslation()
  if (!day.holiday && !day.weeklyOff) return null
  return <span className="font-normal text-muted-foreground not-first:ms-2">{day.holiday ?? t(day.half ? 'leave.calendar.halfOff' : 'leave.calendar.weeklyOff')}</span>
}

function DayBox({ day, name, today, open }: { day: Day; name: string; today: boolean; open: () => void }) {
  const { t } = useTranslation()
  const off = day.holiday || (day.weeklyOff && !day.half)
  return (
    <button
      type="button"
      aria-label={`${name}, ${t('leave.calendar.away', { count: day.people.length })}`}
      onClick={open}
      className={`flex h-full min-h-24 w-full flex-col items-stretch gap-0.5 rounded-lg p-2 text-start text-xs outline-none hover:brightness-97 focus-visible:ring-2 focus-visible:ring-ring ${off ? 'bg-muted text-muted-foreground' : 'border bg-card'}`}
    >
      <span className="flex items-baseline justify-between gap-1">
        <span className={`text-sm font-semibold tabular-nums ${today ? 'min-w-6 rounded-full bg-primary px-1 text-center text-primary-foreground' : ''}`}>{Number(day.date.slice(8))}</span>
        <span className="truncate text-[11px] text-muted-foreground">
          <OffWord day={day} />
        </span>
      </span>
      {day.people.slice(0, NAMES).map((p, i) => (
        <span key={i} className={`truncate rounded px-1.5 py-0.5 ${p.waiting ? 'bg-warning-soft text-warning' : 'bg-info-soft text-info'}`}>
          {p.name}
          {p.part !== 'FULL' && ' ½'}
        </span>
      ))}
      {day.people.length > NAMES && <span className="px-1.5 text-muted-foreground">{t('leave.calendar.more', { count: day.people.length - NAMES })}</span>}
    </button>
  )
}

function People({ people }: { people: Away[] }) {
  const { t } = useTranslation()
  return (
    <ul className="flex flex-col gap-2">
      {people.map((p, i) => (
        <li key={i} className="flex items-start justify-between gap-3">
          <span className="min-w-0">
            <span className="block font-medium break-words">{p.name}</span>
            <span className="block text-muted-foreground">
              {p.leaveType ?? t('time.holidays.optional')}
              {p.part !== 'FULL' && ` · ${t(`leave.mine.part.${p.part}`)}`}
            </span>
          </span>
          {p.waiting && <Badge variant="warning">{t('leave.mine.status.WAITING')}</Badge>}
        </li>
      ))}
    </ul>
  )
}
