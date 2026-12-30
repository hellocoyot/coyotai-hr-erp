import type { TFunction } from 'i18next'
import { Award, Cake, FileClock, Hourglass, LogOut, type LucideIcon, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { type DateFormat, formatDate } from '../company/format'
import { Avatar } from '../employee/Avatar'
import { type DashboardList, type DashboardPerson, dayAndMonth, type ListWidget, PREVIEW } from './dashboardValues'

const ICONS: Record<ListWidget, LucideIcon> = {
  newJoinings: UserPlus,
  onProbation: Hourglass,
  birthdays: Cake,
  anniversaries: Award,
  renewals: FileClock,
  onNotice: LogOut,
}

/** The days a list looks at; the others are about today. */
const PERIOD: Partial<Record<ListWidget, string>> = { newJoinings: 'last30', birthdays: 'next30', anniversaries: 'next30', renewals: 'next60' }

/** One line under a name: the date (and years or notice days) that this list is about. */
function detail(widget: ListWidget, p: DashboardPerson, dateFormat: DateFormat, t: TFunction): string {
  const day = p.date ? (widget === 'birthdays' || widget === 'anniversaries' ? dayAndMonth(p.date, dateFormat) : formatDate(p.date, dateFormat)) : ''
  if (widget === 'anniversaries') return t('dashboard.years', { date: day, count: p.number ?? 0 })
  if (widget === 'onNotice') return p.number == null ? '' : t('dashboard.noticeDays', { count: p.number })
  return t(`dashboard.date.${widget}`, { date: day })
}

/** One of the lists of part 1: people by a date of theirs. */
export function ListCard({ widget, data, dateFormat }: { widget: ListWidget; data: DashboardList; dateFormat: DateFormat }) {
  const { t } = useTranslation()
  const period = PERIOD[widget]
  return (
    <NamesCard
      name={widget}
      icon={ICONS[widget]}
      note={period && t(`dashboard.period.${period}`)}
      count={data.count}
      people={data.items.map((p) => ({ id: p.employeeId, name: p.name, detail: detail(widget, p, dateFormat, t) }))}
    />
  )
}

type Props = {
  /** The key of the title under "dashboard". */
  name: string
  icon: LucideIcon
  /** A short line under the title: which days, or who counts. */
  note?: string
  count: number
  people: { id: string; name: string; detail: string }[]
}

/** A list with how many there are and the first few names; "Show all" opens the whole list in a side panel. */
export function NamesCard({ name, icon: Icon, note, count, people }: Props) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const list = (items: Props['people']) => (
    <ul className="divide-y text-sm">
      {items.map((p) => (
        <li key={p.id} className="relative flex items-center gap-3 px-5 py-3 transition-colors hover:bg-accent/40">
          <Avatar id={p.id} name={p.name} />
          <p className="min-w-0 flex-1">
            <Link className="font-semibold break-words after:absolute after:inset-0" to={`/people/employees/${p.id}`}>
              {p.name}
            </Link>
            <span className="block text-muted-foreground">{p.detail}</span>
          </p>
        </li>
      ))}
    </ul>
  )
  return (
    <Card className="gap-0 overflow-hidden py-0" data-testid={`card-${name}`}>
      <div className="flex min-h-[4.75rem] items-center md:max-xl:min-h-[5.75rem] gap-3 border-b px-5 py-3">
        <Icon aria-hidden className="size-[1.125rem] shrink-0 text-primary" />
        <div className="min-w-0 flex-1">
          <h3 className="font-display text-[1.0625rem] leading-snug font-semibold text-balance">{t(`dashboard.${name}`)}</h3>
          {note && <p className="text-sm text-muted-foreground">{note}</p>}
        </div>
        <span className={`grid h-7 min-w-7 shrink-0 place-items-center rounded-full px-2 text-sm font-semibold tabular-nums ${count ? 'bg-accent text-accent-foreground' : 'bg-secondary text-muted-foreground'}`}>
          {count}
        </span>
      </div>
      {people.length === 0 ? <p className="px-5 py-4 text-sm text-muted-foreground">{t('dashboard.nobody')}</p> : list(people.slice(0, PREVIEW))}
      {count > PREVIEW && (
        <div className="mt-auto border-t px-2 py-1.5">
          <Button size="sm" variant="ghost" onClick={() => setOpen(true)}>
            {t('dashboard.showAll', { count })}
          </Button>
        </div>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t(`dashboard.${name}`)}</SheetTitle>
          </SheetHeader>
          <div className="border-t pb-6">
            {list(people)}
            {count > people.length && <p className="px-5 pt-3 text-xs text-muted-foreground">{t('dashboard.firstOnly', { count: people.length })}</p>}
          </div>
        </SheetContent>
      </Sheet>
    </Card>
  )
}
