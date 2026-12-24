import { CalendarClock, ClipboardList, type LucideIcon, UserPen } from 'lucide-react'

const ICONS: Record<string, LucideIcon> = {
  'profile.change': UserPen,
  'attendance.correction': CalendarClock,
}

/** The picture for a kind of request; a kind without its own gets the general one. */
export function RequestIcon({ type }: { type: string }) {
  const Icon = ICONS[type] ?? ClipboardList
  return (
    <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
      <Icon className="size-5" />
    </span>
  )
}
