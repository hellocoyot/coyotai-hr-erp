import { useQuery } from '@tanstack/react-query'
import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { CorrectionForm } from './CorrectionForm'
import { DayFacts } from './DayLine'
import { todayText } from './punchValues'
import { calendarCells, currentMonth, minutesText, monthRange, moveMonth, statusLook } from './attendanceValues'
import { EmptyState } from '../../components/EmptyState'

/** A day in the month view takes the colours of its status. */
const CELL = {
  success: 'bg-success-soft text-success',
  warning: 'bg-warning-soft text-warning',
  info: 'bg-info-soft text-info',
  destructive: 'bg-danger-soft text-danger',
  secondary: 'bg-secondary text-muted-foreground',
  outline: 'bg-muted text-muted-foreground',
} as const

/** Me → My attendance: my days of a month, calculated from my punches. */
export function MyAttendancePage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const [month, setMonth] = useState(currentMonth)
  const { from, to } = monthRange(month)
  const [asking, setAsking] = useState<string>()
  const days = useQuery({
    queryKey: ['me', 'attendance', month],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/attendance', { params: { query: { from, to } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const rows = days.data ?? []
  const count = (status: string) => rows.filter((d) => d.status === status).length
  const overtime = rows.filter((d) => d.overtimeStatus === 'APPROVED').reduce((sum, d) => sum + d.overtimeMinutes, 0)
  const monthName = new Date(`${month}-01T00:00:00`).toLocaleDateString(undefined, { month: 'long', year: 'numeric' })
  const weekdays = [1, 2, 3, 4, 5, 6, 0].map((d) => new Date(2023, 0, 1 + d).toLocaleDateString(undefined, { weekday: 'narrow' }))
  const shown = rows.filter((d) => d.status !== 'NOT_EMPLOYED')
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('time.attendance.my.title')}
        description={t('time.attendance.my.about')}
        action={<Button onClick={() => setAsking(todayText(new Date()))}>{t('time.correction.title')}</Button>}
      />
      {asking !== undefined && <CorrectionForm key={asking} date={asking} close={() => setAsking(undefined)} />}
      <div className="flex items-center justify-between gap-2">
        <Button variant="outline" size="icon" aria-label={t('time.attendance.previous')} onClick={() => setMonth(moveMonth(month, -1))}>
          <ChevronLeft aria-hidden className="rtl:rotate-180" />
        </Button>
        <h2 className="text-lg font-semibold">{monthName}</h2>
        <Button variant="outline" size="icon" aria-label={t('time.attendance.next')} onClick={() => setMonth(moveMonth(month, 1))}>
          <ChevronRight aria-hidden className="rtl:rotate-180" />
        </Button>
      </div>
      {days.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-40 w-full" />
        </div>
      )}
      {days.isError && <p role="alert">{t('error.unknown')}</p>}
      {days.isSuccess && (
        <>
          <Card className="grid grid-cols-2 gap-x-4 gap-y-5 p-5 sm:grid-cols-4">
            <Summary label={t('time.attendance.summary.present')} value={String(count('PRESENT'))} />
            <Summary label={t('time.attendance.summary.half')} value={String(count('HALF_DAY'))} />
            <Summary label={t('time.attendance.summary.absent')} value={String(count('ABSENT'))} />
            <Summary label={t('time.attendance.summary.overtime')} value={minutesText(overtime)} />
          </Card>
          <Card className="gap-2 p-3 sm:p-5">
            <div role="grid" aria-label={monthName} className="grid grid-cols-7 gap-1 text-center text-xs sm:gap-2">
              {weekdays.map((w, i) => (
                <div key={i} className="py-1 font-medium text-muted-foreground" aria-hidden>
                  {w}
                </div>
              ))}
              {calendarCells(month, rows).map((cell, i) =>
                cell === null ? (
                  <div key={i} />
                ) : (
                  <div key={cell.date} role="gridcell" className={`flex min-h-13 flex-col items-center justify-center rounded-lg p-1 sm:min-h-16 sm:text-sm ${cell.day ? CELL[statusLook[cell.day.status].variant] : 'bg-muted text-muted-foreground'}`}>
                    <span className="tabular-nums">{Number(cell.date.slice(8))}</span>
                    <span className="text-[11px] font-semibold" title={cell.day ? t(`time.attendance.status.${cell.day.status}`) : undefined}>
                      {cell.day ? statusLook[cell.day.status].short : ''}
                    </span>
                  </div>
                ),
              )}
            </div>
            <p className="text-xs text-muted-foreground">{t('time.attendance.legend')}</p>
          </Card>
          {shown.length === 0 && <EmptyState icon={CalendarDays}>{t('time.attendance.my.none')}</EmptyState>}
          {shown.length > 0 && (
            <Card className="gap-0 overflow-hidden py-0">
              <ul className="flex flex-col divide-y">
                {[...shown].reverse().map((d) => (
                  <li key={d.date} className="grid items-center gap-x-6 gap-y-1.5 px-4 py-3.5 sm:grid-cols-[8rem_minmax(0,1fr)_auto] sm:px-5">
                    <span className="font-semibold tabular-nums">{formatDate(d.date, dateFormat)}</span>
                    <DayFacts day={d} timeFormat={timeFormat} />
                    <div>
                      <Button variant="ghost" size="sm" className="max-sm:-ms-3" onClick={() => { setAsking(d.date); window.scrollTo?.({ top: 0 }) }}>
                        {t('time.correction.ask')}
                      </Button>
                    </div>
                  </li>
                ))}
              </ul>
            </Card>
          )}
        </>
      )}
    </div>
  )
}

function Summary({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-col">
      <span className="text-sm text-muted-foreground">{label}</span>
      <span className="mt-0.5 font-display text-3xl font-bold tracking-tight tabular-nums">{value}</span>
    </div>
  )
}
