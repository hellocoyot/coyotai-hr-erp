import { addDays } from '../attendance/punchValues'
import { monthRange } from '../attendance/attendanceValues'

/** The month as weeks starting on Monday, with empty places before the 1st and after the last day. */
export function monthWeeks<T extends { date: string }>(month: string, days: T[]): (T | null)[][] {
  const { from, to } = monthRange(month)
  const byDate = new Map(days.map((d) => [d.date, d]))
  const lead = (new Date(`${from}T00:00:00Z`).getUTCDay() + 6) % 7
  const cells: (T | null)[] = Array.from({ length: lead }, () => null)
  for (let date = from; date <= to; date = addDays(date, 1)) cells.push(byDate.get(date) ?? null)
  while (cells.length % 7 !== 0) cells.push(null)
  return Array.from({ length: cells.length / 7 }, (_, i) => cells.slice(i * 7, i * 7 + 7))
}

export const monthName = (month: string) => new Date(`${month}-01T00:00:00`).toLocaleDateString(undefined, { month: 'long', year: 'numeric' })
