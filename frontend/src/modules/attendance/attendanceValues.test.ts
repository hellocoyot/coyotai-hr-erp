import { describe, expect, it } from 'vitest'
import { calendarCells, currentMonth, minutesText, monthRange, moveMonth, type DayView } from './attendanceValues'

describe('attendance values', () => {
  it('writes minutes as hours and minutes', () => {
    expect(minutesText(485)).toBe('8h 05m')
    expect(minutesText(0)).toBe('0h 00m')
    expect(minutesText(600)).toBe('10h 00m')
  })

  it('moves months across years', () => {
    expect(moveMonth('2026-12', 1)).toBe('2027-01')
    expect(moveMonth('2027-01', -1)).toBe('2026-12')
    expect(moveMonth('2026-03', -3)).toBe('2025-12')
  })

  it('knows the first and last day of a month, leap years included', () => {
    expect(monthRange('2026-12')).toEqual({ from: '2026-12-01', to: '2026-12-31' })
    expect(monthRange('2028-02')).toEqual({ from: '2028-02-01', to: '2028-02-29' })
    expect(monthRange('2027-02')).toEqual({ from: '2027-02-01', to: '2027-02-28' })
  })

  it('names the current month from the phone calendar', () => {
    expect(currentMonth(new Date(2026, 11, 23))).toBe('2026-12')
  })

  it('lays the month out in weeks that start on Monday', () => {
    // 1 December 2026 is a Tuesday: one empty cell before it.
    const day = { date: '2026-12-02', status: 'PRESENT' } as DayView
    const cells = calendarCells('2026-12', [day])
    expect(cells[0]).toBeNull()
    expect(cells[1]?.date).toBe('2026-12-01')
    expect(cells[1]?.day).toBeUndefined()
    expect(cells[2]?.day).toBe(day)
    expect(cells.filter(Boolean)).toHaveLength(31)
    // A month starting on Monday has no empty cell (1 June 2026).
    expect(calendarCells('2026-06', [])[0]?.date).toBe('2026-06-01')
    // A month starting on Sunday has six (1 November 2026).
    expect(calendarCells('2026-11', []).filter((c) => c === null)).toHaveLength(6)
  })
})
