import { CalendarClock, ClipboardList, type LucideIcon, Plane, UserPen } from 'lucide-react'

const ICONS: Record<string, LucideIcon> = {
  'profile.change': UserPen,
  'attendance.correction': CalendarClock,
  'leave.request': Plane,
  'leave.cancellation': Plane,
}

/** The picture for a kind of request; a kind without its own gets the general one. */
export const requestIcon = (type: string): LucideIcon => ICONS[type] ?? ClipboardList
