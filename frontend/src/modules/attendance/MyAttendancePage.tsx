import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight } from 'lucide-react'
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
    <div className="flex flex-col gap-5">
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
          <Card className="grid grid-cols-2 gap-3 p-5 sm:grid-cols-4">
            <Summary label={t('time.attendance.summary.present')} value={String(count('PRESENT'))} />
            <Summary label={t('time.attendance.summary.half')} value={String(count('HALF_DAY'))} />
            <Summary label={t('time.attendance.summary.absent')} value={String(count('ABSENT'))} />
            <Summary label={t('time.attendance.summary.overtime')} value={minutesText(overtime)} />
          </Card>
          <Card className="gap-2 p-3 sm:p-5">
            <div role="grid" aria-label={monthName} className="grid grid-cols-7 gap-1 text-center text-xs">
              {weekdays.map((w, i) => (
                <div key={i} className="py-1 font-medium text-muted-foreground" aria-hidden>
                  {w}
                </div>
              ))}
              {calendarCells(month, rows).map((cell, i) =>
                cell === null ? (
                  <div key={i} />
                ) : (
                  <div key={cell.date} role="gridcell" className="flex min-h-12 flex-col items-center rounded-md border p-1">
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
          {shown.length === 0 && <p className="text-sm text-muted-foreground">{t('time.attendance.my.none')}</p>}
          {shown.length > 0 && (
            <Card className="p-5">
              <ul className="flex flex-col divide-y">
                {[...shown].reverse().map((d) => (
                  <li key={d.date} className="flex flex-col gap-1 py-3">
                    <span className="font-medium">{formatDate(d.date, dateFormat)}</span>
                    <DayFacts day={d} timeFormat={timeFormat} />
                    <div>
                      <Button variant="ghost" size="sm" onClick={() => { setAsking(d.date); window.scrollTo?.({ top: 0 }) }}>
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
      <span className="text-xl font-semibold tabular-nums">{value}</span>
    </div>
  )
}
