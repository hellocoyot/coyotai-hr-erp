import type { TFunction } from 'i18next'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { type DateFormat, formatDate } from '../company/format'
import { type DashboardList, type DashboardPerson, dayAndMonth, type ListWidget, PREVIEW } from './dashboardValues'

/** One line under a name: the date (and years or notice days) that this list is about. */
function detail(widget: ListWidget, p: DashboardPerson, dateFormat: DateFormat, t: TFunction): string {
  const day = p.date ? (widget === 'birthdays' || widget === 'anniversaries' ? dayAndMonth(p.date, dateFormat) : formatDate(p.date, dateFormat)) : ''
  if (widget === 'anniversaries') return t('dashboard.years', { date: day, count: p.number ?? 0 })
  if (widget === 'onNotice') return p.number == null ? '' : t('dashboard.noticeDays', { count: p.number })
  return t(`dashboard.date.${widget}`, { date: day })
}

/** A number with the first few names; "Show all" opens the whole list in a side panel. */
export function ListCard({ widget, data, dateFormat }: { widget: ListWidget; data: DashboardList; dateFormat: DateFormat }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const people = (items: DashboardPerson[]) => (
    <ul className="flex flex-col gap-2.5 text-sm">
      {items.map((p) => (
        <li key={`${p.employeeId}`}>
          <Link className="font-medium underline-offset-4 hover:underline" to={`/people/employees/${p.employeeId}`}>
            {p.name}
          </Link>
          <span className="block text-muted-foreground">{detail(widget, p, dateFormat, t)}</span>
        </li>
      ))}
    </ul>
  )
  return (
    <Card className="gap-3 p-4 sm:p-5" data-testid={`card-${widget}`}>
      <div>
        <h2 className="font-sans text-sm font-medium text-muted-foreground">{t(`dashboard.${widget}`)}</h2>
        <p className="mt-1 font-display text-4xl font-bold tracking-tight tabular-nums">{data.count}</p>
      </div>
      {data.items.length === 0 ? <p className="text-sm text-muted-foreground">{t('dashboard.nobody')}</p> : people(data.items.slice(0, PREVIEW))}
      {data.count > PREVIEW && (
        <Button size="sm" variant="outline" className="self-start" onClick={() => setOpen(true)}>
          {t('dashboard.showAll', { count: data.count })}
        </Button>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t(`dashboard.${widget}`)}</SheetTitle>
          </SheetHeader>
          <div className="px-5 pb-6">
            {people(data.items)}
            {data.count > data.items.length && <p className="pt-3 text-xs text-muted-foreground">{t('dashboard.firstOnly', { count: data.items.length })}</p>}
          </div>
        </SheetContent>
      </Sheet>
    </Card>
  )
}
