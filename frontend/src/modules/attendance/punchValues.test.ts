import { expect, test } from 'vitest'
import { addDays, addProblem, blankAdd, cancelProblem, clockText, locationProblem, networkLines, nextKind, rangeOk, todayText } from './punchValues'

test('the clock is shown for the branch, not for the phone', () => {
  // 03:35 UTC is 09:05 in India and 12:35 in Tokyo.
  expect(clockText('2026-12-02T03:35:00Z', 'Asia/Kolkata', 'H24')).toBe('09:05')
  expect(clockText('2026-12-02T03:35:00Z', 'Asia/Tokyo', 'H24')).toBe('12:35')
  expect(clockText('2026-12-02T03:35:00Z', 'Asia/Kolkata', 'H12')).toBe('9:05 AM')
  expect(clockText('2026-12-02T12:35:09Z', 'UTC', 'H12', true)).toBe('12:35:09 PM')
  expect(clockText('2026-12-02T00:05:00Z', 'UTC', 'H24')).toBe('00:05')
})

test('the next punch to offer follows the last one that counts', () => {
  expect(nextKind([])).toBe('IN')
  expect(nextKind([{ kind: 'IN', cancelled: false }])).toBe('OUT')
  expect(nextKind([{ kind: 'IN', cancelled: false }, { kind: 'OUT', cancelled: false }])).toBe('IN')
  expect(nextKind([{ kind: 'IN', cancelled: false }, { kind: 'OUT', cancelled: true }])).toBe('OUT')
  expect(nextKind([{ kind: 'IN', cancelled: true }])).toBe('IN')
})

test('days move by the calendar, across month ends and the leap day', () => {
  expect(addDays('2026-12-22', -6)).toBe('2026-12-16')
  expect(addDays('2026-12-01', -1)).toBe('2026-11-30')
  expect(addDays('2028-03-01', -1)).toBe('2028-02-29')
  expect(addDays('2027-03-01', -1)).toBe('2027-02-28')
  expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
})

test('a phone that gives no location is explained', () => {
  expect(locationProblem(1)).toBe('time.punch.gps.denied')
  expect(locationProblem(2)).toBe('time.punch.gps.unavailable')
  expect(locationProblem(3)).toBe('time.punch.gps.timeout')
  expect(locationProblem(undefined)).toBe('time.punch.gps.unsupported')
})

test("HR's new punch needs a person, a day, a time and a reason", () => {
  const ok = { ...blankAdd('2026-12-20'), employeeId: 'e1', time: '09:05', reason: 'Phone died' }
  expect(addProblem(ok)).toBeUndefined()
  expect(addProblem({ ...ok, employeeId: '' })).toBe('time.punch.hr.problem.person')
  expect(addProblem({ ...ok, time: '' })).toBe('time.punch.hr.problem.when')
  expect(addProblem({ ...ok, date: '' })).toBe('time.punch.hr.problem.when')
  expect(addProblem({ ...ok, reason: ' ab ' })).toBe('error.punch.reason')
  expect(cancelProblem('no')).toBe('error.punch.reason')
  expect(cancelProblem('Wrong person')).toBeUndefined()
})

test('office networks are put one to a line', () => {
  expect(networkLines('203.0.113.0/24, 192.0.2.77;  198.51.100.1')).toBe('203.0.113.0/24\n192.0.2.77\n198.51.100.1')
  expect(networkLines('  ')).toBe('')
})

test('the list covers at most 31 days, first day first', () => {
  expect(rangeOk('2026-12-01', '2026-12-01')).toBe(true)
  expect(rangeOk('2026-12-01', '2026-12-31')).toBe(true)
  expect(rangeOk('2026-12-01', '2027-01-01')).toBe(false)
  expect(rangeOk('2026-12-02', '2026-12-01')).toBe(false)
  expect(rangeOk('', '2026-12-01')).toBe(false)
  expect(todayText(new Date(2026, 0, 5))).toBe('2026-01-05')
})
