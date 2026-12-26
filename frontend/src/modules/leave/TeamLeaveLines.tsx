import { ChevronRight } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import type { DateFormat } from '../company/format'
import { Avatar } from '../employee/Avatar'
import { daysText } from './leaveValues'
import { datesText, statusVariant, type TeamLeave } from './myLeaveValues'

/** Leave requests, one line each; tap one to open it. {@code named}: with whose leave it is. */
export function TeamLeaveLines({ items, named, format, open }: { items: TeamLeave[]; named: boolean; format: DateFormat; open: (item: TeamLeave) => void }) {
  const { t } = useTranslation()
  return (
    <ul className="divide-y">
      {items.map((item) => {
        const r = item.request
        const live = r.status === 'WAITING' || r.status === 'SENT_BACK' || r.status === 'APPROVED'
        return (
          <li key={r.id} className="relative flex items-center gap-3 py-3 ps-4 pe-10 text-sm transition-colors hover:bg-accent/40 sm:ps-5">
            {named && <Avatar id={item.employeeId} name={item.employeeName} />}
            <div className="min-w-0 flex-1">
              {/* The button covers the whole line. */}
              <button
                type="button"
                onClick={() => open(item)}
                className="text-start font-semibold break-words outline-none after:absolute after:inset-0 focus-visible:after:ring-2 focus-visible:after:ring-ring focus-visible:after:ring-inset"
              >
                {named ? item.employeeName : r.leaveType}
              </button>
              {named && <span className="ms-2 inline-block whitespace-nowrap text-muted-foreground">{item.employeeNumber}</span>}
              <p className="text-muted-foreground tabular-nums">
                {named && `${r.leaveType} · `}
                {datesText(t, r, format)}
                {live && ` · ${daysText(t, r.days)}`}
              </p>
            </div>
            <div className="flex shrink-0 flex-col items-end gap-1">
              <Badge variant={statusVariant[r.status]}>{t(r.status === 'SENT_BACK' ? 'leave.hr.sentBack' : `leave.mine.status.${r.status}`)}</Badge>
              {live && r.documentNeeded && !r.documentGiven && <Badge variant="warning">{t('leave.mine.missing')}</Badge>}
            </div>
            <ChevronRight aria-hidden className="absolute end-4 size-4 text-muted-foreground rtl:rotate-180" />
          </li>
        )
      })}
    </ul>
  )
}
