import type { components } from '../../api/schema'
import { addDays, todayText } from './punchValues'

export type DayView = components['schemas']['AttendanceDayView']
export type Totals = components['schemas']['AttendanceTotals']
export type DayStatus = DayView['status']

/** 485 minutes as "8h 05m". */
export function minutesText(minutes: number): string {
  return `${Math.floor(minutes / 60)}h ${String(minutes % 60).padStart(2, '0')}m`
}

/** The month a date is in, written 2026-12. */
export const monthOf = (date: string) => date.slice(0, 7)

export const currentMonth = (now: Date = new Date()) => monthOf(todayText(now))

/** A month moved by some months, written 2026-12. */
export function moveMonth(month: string, by: number): string {
  const [y, m] = month.split('-').map(Number)
  const moved = new Date(Date.UTC(y, m - 1 + by, 1))
  return moved.toISOString().slice(0, 7)
}

/** First and last day of a month. */
export function monthRange(month: string): { from: string; to: string } {
  const from = `${month}-01`
  return { from, to: addDays(`${moveMonth(month, 1)}-01`, -1) }
}

export type Cell = { date: string; day?: DayView } | null

/** The month as weeks starting on Monday: empty cells before the 1st, then each date with its calculated day. */
export function calendarCells(month: string, days: DayView[]): Cell[] {
  const { from, to } = monthRange(month)
  const byDate = new Map(days.map((d) => [d.date, d]))
  const [y, m] = month.split('-').map(Number)
  const lead = (new Date(Date.UTC(y, m - 1, 1)).getUTCDay() + 6) % 7
  const cells: Cell[] = Array.from({ length: lead }, () => null)
  for (let date = from; date <= to; date = addDays(date, 1)) cells.push({ date, day: byDate.get(date) })
  return cells
}

/** The same cells as rows of seven, the last row filled up with empty ones. */
export function calendarWeeks(month: string, days: DayView[]): Cell[][] {
  const cells = calendarCells(month, days)
  while (cells.length % 7 !== 0) cells.push(null)
  return Array.from({ length: cells.length / 7 }, (_, i) => cells.slice(i * 7, i * 7 + 7))
}

/** Days that count as leave, paid or not: 0, 0.5 or 1 for each day. */
export const leaveDays = (d: Pick<DayView, 'paidLeaveDays' | 'unpaidLeaveDays'>) => d.paidLeaveDays + d.unpaidLeaveDays

/** The totals of a month as the server counts them: half a day of leave is in the leave, and only the other half here. */
export function dayTotals(days: DayView[]) {
  const total = { present: 0, half: 0, absent: 0, leave: 0 }
  for (const d of days) {
    const leave = leaveDays(d)
    total.leave += leave
    if (d.status === 'PRESENT') total[leave > 0 ? 'half' : 'present'] += 1
    if (d.status === 'HALF_DAY') total[leave > 0 ? 'absent' : 'half'] += leave > 0 ? 0.5 : 1
    if (d.status === 'ABSENT') total.absent += 1
  }
  return total
}

/** The approved overtime of a day: the automatic one of before planned extra work, and the overtime that was asked for. */
export const approvedOvertime = (d: DayView) =>
  (d.overtimeStatus === 'APPROVED' ? d.overtimeMinutes : 0) +
  d.extraWork.filter((w) => w.kind === 'OVERTIME' && w.approvalStatus === 'APPROVED').reduce((sum, w) => sum + w.overtimeMinutes, 0)

/** How a status looks: one short letter group for the calendar, and a badge style. */
export const statusLook: Record<DayStatus, { short: string; variant: 'success' | 'warning' | 'info' | 'secondary' | 'destructive' | 'outline' }> = {
  PRESENT: { short: 'P', variant: 'success' },
  HALF_DAY: { short: 'H', variant: 'warning' },
  ABSENT: { short: 'A', variant: 'destructive' },
  WEEKLY_OFF: { short: 'WO', variant: 'secondary' },
  HOLIDAY: { short: 'HOL', variant: 'info' },
  MISSING_PUNCH: { short: '?', variant: 'destructive' },
  NO_SHIFT: { short: '–', variant: 'outline' },
  NOT_EMPLOYED: { short: '', variant: 'outline' },
  IN_PROGRESS: { short: '…', variant: 'secondary' },
  ON_LEAVE: { short: 'L', variant: 'info' },
  UNPAID_LEAVE: { short: 'UL', variant: 'warning' },
}
