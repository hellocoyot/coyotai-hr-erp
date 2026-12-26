import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { moveMonth } from '../attendance/attendanceValues'
import { monthName } from './leaveCalendarValues'

/** The month that is shown, with the one before and the one after. */
export function MonthSwitch({ month, change }: { month: string; change: (month: string) => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex items-center gap-1">
      <Button variant="outline" size="icon" aria-label={t('time.attendance.previous')} onClick={() => change(moveMonth(month, -1))}>
        <ChevronLeft aria-hidden className="rtl:rotate-180" />
      </Button>
      <h2 className="min-w-36 text-center text-base font-semibold sm:min-w-40">{monthName(month)}</h2>
      <Button variant="outline" size="icon" aria-label={t('time.attendance.next')} onClick={() => change(moveMonth(month, 1))}>
        <ChevronRight aria-hidden className="rtl:rotate-180" />
      </Button>
    </div>
  )
}
