import { ChevronRight } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from '../employee/Avatar'
import { type ExtraWork, kindText, planOf, resultOf, statusLooks } from './extraWork'

/** Requests for extra work, one line each; tap one to open it. {@code named}: with whose it is. */
export function ExtraWorkLines({ items, named, open }: { items: ExtraWork[]; named?: boolean; open: (id: string) => void }) {
  const { t } = useTranslation()
  const settings = useCompanySettings().data
  return (
    <ul className="divide-y">
      {items.map((work) => (
        <li key={work.id} className="relative flex flex-wrap items-center gap-x-3 gap-y-1.5 py-3 ps-4 pe-10 text-sm transition-colors hover:bg-accent/40 sm:ps-5">
          {named && <Avatar id={work.employeeId} name={work.employeeName} />}
          <div className="min-w-0 flex-1 basis-48">
            {/* The button covers the whole line. */}
            <button
              type="button"
              onClick={() => open(work.id)}
              className="text-start font-semibold break-words outline-none after:absolute after:inset-0 focus-visible:after:ring-2 focus-visible:after:ring-ring focus-visible:after:ring-inset"
            >
              {named ? work.employeeName : kindText(t, work)}
            </button>
            {named && <span className="ms-2 inline-block whitespace-nowrap text-muted-foreground">{work.employeeNumber}</span>}
            {named && <p>{kindText(t, work)}</p>}
            <p className="text-muted-foreground tabular-nums">{planOf(t, work, settings?.dateFormat ?? 'DAY_MONTH_YEAR', settings?.timeFormat ?? 'H24')}</p>
          </div>
          <div className="flex flex-col items-start gap-1 sm:items-end">
            <Badge variant={statusLooks[work.status]}>{t(`time.extra.status.${work.status}`)}</Badge>
            {work.state === 'WORKED' && <span className="text-muted-foreground tabular-nums">{resultOf(t, work)}</span>}
          </div>
          <ChevronRight aria-hidden className="absolute end-4 top-1/2 size-4 -translate-y-1/2 text-muted-foreground rtl:rotate-180" />
        </li>
      ))}
    </ul>
  )
}
