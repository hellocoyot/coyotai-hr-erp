import { describe, expect, it } from 'vitest'
import { barPercent, dayAndMonth, filterQuery } from './dashboardValues'

describe('dayAndMonth', () => {
  it('shows only the day and month, in the way the company writes dates, whatever the year', () => {
    expect(dayAndMonth('2027-01-05', 'DAY_MONTH_YEAR')).toBe('05/01')
    expect(dayAndMonth('1990-12-31', 'MONTH_DAY_YEAR')).toBe('12/31')
    expect(dayAndMonth('2027-01-05', 'YEAR_MONTH_DAY')).toBe('01-05')
    expect(dayAndMonth('1990-12-31', 'DAY_MONTH_NAME_YEAR')).toBe('31 Dec')
  })
})

describe('barPercent', () => {
  it('is relative to the longest bar', () => {
    expect(barPercent(10, 10)).toBe(100)
    expect(barPercent(5, 10)).toBe(50)
  })
  it('keeps a small group visible and handles an empty company', () => {
    expect(barPercent(1, 1000)).toBe(2)
    expect(barPercent(0, 0)).toBe(0)
  })
})

describe('filterQuery', () => {
  it('leaves out what is not chosen', () => {
    expect(filterQuery('', '')).toEqual({})
    expect(filterQuery('l1', '')).toEqual({ legalEntityId: 'l1' })
    expect(filterQuery('l1', 'b1')).toEqual({ legalEntityId: 'l1', branchId: 'b1' })
  })
})
