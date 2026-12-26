import { useMutation, useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight, PartyPopper } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import { SectionCard } from '../../components/SectionCard'
import { todayText, weekdayText } from '../attendance/punchValues'
import { formatDate, type DateFormat } from '../company/format'
import { Refused } from './leaveValues'
import { problemText } from './myLeaveValues'
import { useRefreshTeamLeave } from './useTeamLeave'

function useYear(employeeId: string, year: number) {
  return useQuery({
    queryKey: ['employees', employeeId, 'optional-holidays', year],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/employees/{employeeId}/optional-holidays', { params: { path: { employeeId }, query: { year } } })
      if (!data) throw new Refused(error)
      return data
    },
  })
}

/** The optional holidays of one employee, on their Leave tab. Not shown when neither this year nor the next has any. */
export function OptionalHolidaysCard({ employeeId, format }: { employeeId: string; format: DateFormat }) {
  const { t } = useTranslation()
  const thisYear = Number(todayText().slice(0, 4))
  const [year, setYear] = useState(thisYear)
  const now = useYear(employeeId, thisYear)
  const next = useYear(employeeId, thisYear + 1)
  const chosen = useYear(employeeId, year)
  const refresh = useRefreshTeamLeave()
  const change = useMutation({
    mutationFn: async ({ date, pick }: { date: string; pick: boolean }) => {
      const params = { params: { path: { employeeId, date } } }
      const path = '/api/v1/employees/{employeeId}/optional-holidays/{date}'
      const { error, response } = pick ? await api.PUT(path, params) : await api.DELETE(path, params)
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: refresh,
    onError: (error) => toast.error(problemText(t, error.message, error instanceof Refused ? error.items : [], format, true)),
  })
  if (!now.data?.days.length && !next.data?.days.length) return null
  return (
    <SectionCard
      icon={PartyPopper}
      title={t('leave.optional.title')}
      about={chosen.data && t('leave.optional.picked', { picked: chosen.data.picked, limit: chosen.data.limit })}
      padded={false}
      action={
        <span className="flex items-center gap-1">
          <Button variant="outline" size="icon" aria-label={t('time.my.previousYear')} onClick={() => setYear(year - 1)}>
            <ChevronLeft aria-hidden className="rtl:rotate-180" />
          </Button>
          <span className="min-w-12 text-center text-sm font-semibold tabular-nums">{year}</span>
          <Button variant="outline" size="icon" aria-label={t('time.my.nextYear')} onClick={() => setYear(year + 1)}>
            <ChevronRight aria-hidden className="rtl:rotate-180" />
          </Button>
        </span>
      }
    >
      {chosen.data?.days.length === 0 && <p className="px-4 py-6 text-center text-sm text-muted-foreground sm:px-5">{t('leave.optional.none')}</p>}
      <ul className="divide-y">
        {chosen.data?.days.map((d) => (
          <li key={d.date} className="flex items-center justify-between gap-3 px-4 py-3 text-sm sm:px-5">
            <span className="min-w-0">
              <span className="block font-semibold break-words">{d.name}</span>
              <span className="block text-muted-foreground tabular-nums">
                {weekdayText(d.date)} {formatDate(d.date, format)}
              </span>
            </span>
            <span className="flex shrink-0 flex-wrap items-center justify-end gap-2">
              {d.picked && <Badge variant="success">{t('leave.optional.isPicked')}</Badge>}
              {d.onWeeklyOff && <Badge variant="secondary">{t('time.my.onWeeklyOff')}</Badge>}
              {d.canChange && (
                <Button
                  size="sm"
                  variant="outline"
                  disabled={change.isPending}
                  aria-label={t(d.picked ? 'leave.optional.undoName' : 'leave.optional.pickName', { name: d.name })}
                  onClick={() => change.mutate({ date: d.date, pick: !d.picked })}
                >
                  {t(d.picked ? 'leave.optional.undo' : 'leave.optional.pick')}
                </Button>
              )}
            </span>
          </li>
        ))}
      </ul>
    </SectionCard>
  )
}
