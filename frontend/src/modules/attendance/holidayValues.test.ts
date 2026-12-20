import { describe, expect, it } from 'vitest'
import { blankCalendar, blankHoliday, calendarProblem, holidayProblem } from './holidayValues'

describe('holiday calendar values', () => {
  it('accepts a normal calendar and finds the first problem', () => {
    expect(calendarProblem({ ...blankCalendar(2026), name: 'Kochi 2026' })).toBeNull()
    expect(calendarProblem({ ...blankCalendar(2026), name: 'Kochi 2026', country: 'in' })).toBeNull()
    expect(calendarProblem({ ...blankCalendar(2026), name: ' ' })).toBe('error.calendar.name')
    expect(calendarProblem({ ...blankCalendar(1999), name: 'x' })).toBe('error.calendar.year')
    expect(calendarProblem({ ...blankCalendar(2026), name: 'x', country: 'India' })).toBe('error.calendar.country')
    expect(calendarProblem({ ...blankCalendar(2026), name: 'x', optionalLimit: '31' })).toBe('error.calendar.optional-limit')
    expect(calendarProblem({ ...blankCalendar(2026), name: 'x', optionalLimit: '' })).toBe('error.calendar.optional-limit')
  })

  it('keeps a holiday inside the calendar year', () => {
    expect(holidayProblem({ ...blankHoliday(2026), date: '2026-12-25', name: 'Christmas' }, 2026)).toBeNull()
    expect(holidayProblem({ ...blankHoliday(2026), date: '2027-01-01', name: 'New year' }, 2026)).toBe('error.holiday.year')
    expect(holidayProblem({ ...blankHoliday(2026), date: '', name: 'x' }, 2026)).toBe('error.holiday.date')
    expect(holidayProblem({ ...blankHoliday(2026), date: '2026-12-25', name: '' }, 2026)).toBe('error.holiday.name')
  })
})
