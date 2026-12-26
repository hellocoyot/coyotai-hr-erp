import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { currentMonth } from '../attendance/attendanceValues'
import { weekdayText } from '../attendance/punchValues'
import { formatDate, type DateFormat } from '../company/format'
import { Refused, refusedText } from './leaveValues'
import { MonthSwitch } from './MonthSwitch'

/** The colleagues of my department at my branch who are away, by day: only their names. */
export function WhoIsAway({ format }: { format: DateFormat }) {
  const { t } = useTranslation()
  const [month, setMonth] = useState(currentMonth)
  const away = useQuery({
    queryKey: ['me', 'leave', 'away', month],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/me/leave/away', { params: { query: { month: `${month}-01` } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const days = away.data?.days.filter((d) => d.people.length > 0 || d.holiday) ?? []
  return (
    <div className="flex flex-col gap-4 pb-6 text-sm">
      {away.data && (
        <p className="-mt-3 px-5 text-muted-foreground">
          {away.data.department ? t('leave.calendar.awayAbout', { department: away.data.department, branch: away.data.branch }) : t('leave.calendar.noDepartment')}
        </p>
      )}
      <div className="px-5">
        <MonthSwitch month={month} change={setMonth} />
      </div>
      {away.isPending && <Skeleton className="mx-5 h-32" />}
      {away.isError && (
        <p role="alert" className="px-5">
          {refusedText(t, away.error)}
        </p>
      )}
      {away.isSuccess && days.length === 0 && <p className="px-5 text-muted-foreground">{t('leave.calendar.nobodyMonth')}</p>}
      {days.length > 0 && (
        <ul className="divide-y border-t">
          {days.map((d) => (
            <li key={d.date} className="px-5 py-3">
              <p className="font-semibold tabular-nums">
                {weekdayText(d.date)} {formatDate(d.date, format)}
                {(d.holiday || d.weeklyOff) && <span className="ms-2 font-normal text-muted-foreground">{d.holiday ?? t(d.half ? 'leave.calendar.halfOff' : 'leave.calendar.weeklyOff')}</span>}
              </p>
              {d.people.map((p, i) => (
                <p key={i} className="break-words">
                  {p.name}
                  {p.half && <span className="text-muted-foreground"> · {t('leave.calendar.half')}</span>}
                </p>
              ))}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
