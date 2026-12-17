import { describe, expect, it } from 'vitest'
import { formatDate, formatTime } from './format'

describe('company date and time formats', () => {
  it('shows a business date in each format without any time zone shift', () => {
    expect(formatDate('2026-12-07', 'DAY_MONTH_YEAR')).toBe('07/12/2026')
    expect(formatDate('2026-12-07', 'MONTH_DAY_YEAR')).toBe('12/07/2026')
    expect(formatDate('2026-12-07', 'YEAR_MONTH_DAY')).toBe('2026-12-07')
    expect(formatDate('2026-12-07', 'DAY_MONTH_NAME_YEAR')).toBe('07 Dec 2026')
  })

  it('formats a moment in the local day', () => {
    expect(formatDate(new Date(2026, 0, 31, 23, 59), 'DAY_MONTH_NAME_YEAR')).toBe('31 Jan 2026')
  })

  it('shows 12-hour and 24-hour times, including midnight and noon', () => {
    expect(formatTime(new Date(2026, 0, 1, 0, 5), 'H12')).toBe('12:05 AM')
    expect(formatTime(new Date(2026, 0, 1, 12, 0), 'H12')).toBe('12:00 PM')
    expect(formatTime(new Date(2026, 0, 1, 15, 30), 'H12')).toBe('3:30 PM')
    expect(formatTime(new Date(2026, 0, 1, 15, 30), 'H24')).toBe('15:30')
    expect(formatTime(new Date(2026, 0, 1, 0, 5), 'H24')).toBe('00:05')
  })
})
