import { CalendarClock, ClipboardList, type LucideIcon, UserPen } from 'lucide-react'
import { IconTile } from '../../components/IconTile'

const ICONS: Record<string, LucideIcon> = {
  'profile.change': UserPen,
  'attendance.correction': CalendarClock,
}

/** The picture for a kind of request; a kind without its own gets the general one. */
export function RequestIcon({ type }: { type: string }) {
  return <IconTile icon={ICONS[type] ?? ClipboardList} />
}
