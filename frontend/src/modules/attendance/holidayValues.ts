import type { components } from '../../api/schema'

export type CalendarView = components['schemas']['HolidayCalendarView']
export type HolidayView = components['schemas']['HolidayView']

export type CalendarFormValues = { name: string; year: string; country: string; optionalLimit: string }

export const blankCalendar = (year: number): CalendarFormValues => ({ name: '', year: String(year), country: '', optionalLimit: '2' })

export const fromCalendar = (c: CalendarView): CalendarFormValues => ({ name: c.name, year: String(c.year), country: c.country ?? '', optionalLimit: String(c.optionalLimit) })

/** The first problem with the typed calendar, as a translation key, or null. The server checks everything again. */
export function calendarProblem(v: CalendarFormValues): string | null {
  if (!v.name.trim() || v.name.trim().length > 100) return 'error.calendar.name'
  const year = Number(v.year)
  if (!Number.isInteger(year) || year < 2000 || year > 2100) return 'error.calendar.year'
  if (v.country.trim() && !/^[A-Za-z]{2}$/.test(v.country.trim())) return 'error.calendar.country'
  const limit = Number(v.optionalLimit)
  if (v.optionalLimit.trim() === '' || !Number.isInteger(limit) || limit < 0 || limit > 30) return 'error.calendar.optional-limit'
  return null
}

export type HolidayFormValues = { date: string; name: string; optional: boolean }

export const blankHoliday = (year: number): HolidayFormValues => ({ date: `${year}-01-01`, name: '', optional: false })

/** The first problem with the typed holiday: the date must be in the calendar's year. */
export function holidayProblem(v: HolidayFormValues, year: number): string | null {
  if (!v.name.trim() || v.name.trim().length > 100) return 'error.holiday.name'
  if (!/^\d{4}-\d{2}-\d{2}$/.test(v.date)) return 'error.holiday.date'
  if (Number(v.date.slice(0, 4)) !== year) return 'error.holiday.year'
  return null
}
