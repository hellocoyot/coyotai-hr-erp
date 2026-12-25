import { describe, expect, it } from 'vitest'
import { blankShift, crossesMidnight, fromShift, hoursText, latestFullDay, minutesOfHours, shiftBody, shiftProblem, spanMinutes, unreachableFullDay, type ShiftFormValues } from './shiftValues'

const day = (change: Partial<ShiftFormValues> = {}): ShiftFormValues => ({ ...blankShift(), name: 'General', code: 'G', ...change })

describe('shift values', () => {
  it('turns hours into minutes and back', () => {
    expect(minutesOfHours('8')).toBe(480)
    expect(minutesOfHours('7.5')).toBe(450)
    expect(minutesOfHours('7,5')).toBe(450)
    expect(minutesOfHours('')).toBeNull()
    expect(minutesOfHours('0')).toBeNull()
    expect(minutesOfHours('abc')).toBeNull()
    expect(hoursText(450)).toBe('7.5')
    expect(hoursText(480)).toBe('8')
  })

  it('counts the span past midnight', () => {
    expect(spanMinutes('09:00', '18:00')).toBe(540)
    expect(spanMinutes('22:00', '06:00')).toBe(480)
    expect(crossesMidnight(day({ startTime: '22:00', endTime: '06:00' }))).toBe(true)
    expect(crossesMidnight(day())).toBe(false)
    expect(crossesMidnight(day({ flexible: true, startTime: '22:00', endTime: '06:00' }))).toBe(false)
  })

  it('accepts an ordinary shift and a night shift', () => {
    expect(shiftProblem(day())).toBeNull()
    expect(shiftProblem(day({ startTime: '22:00', endTime: '06:00', breakMinutes: '30', fullHours: '7.5', halfHours: '3.75' }))).toBeNull()
  })

  it('finds the first problem', () => {
    expect(shiftProblem(day({ name: ' ' }))).toBe('error.shift.name')
    expect(shiftProblem(day({ code: '' }))).toBe('error.shift.code')
    expect(shiftProblem(day({ startTime: '' }))).toBe('error.shift.times')
    expect(shiftProblem(day({ startTime: '09:00', endTime: '09:00' }))).toBe('error.shift.times')
    expect(shiftProblem(day({ breakMinutes: '300' }))).toBe('error.shift.minutes')
    expect(shiftProblem(day({ breakMinutes: '1.5' }))).toBe('error.shift.minutes')
    expect(shiftProblem(day({ halfHours: '8' }))).toBe('error.shift.hours')
    expect(shiftProblem(day({ halfHours: '0.2' }))).toBe('error.shift.hours')
    expect(shiftProblem(day({ startTime: '09:00', endTime: '10:00', breakMinutes: '60', fullHours: '0.7', halfHours: '0.3' }))).toBe('error.shift.break-long')
  })

  it('checks a flexible window', () => {
    expect(shiftProblem(day({ flexible: true, startTime: '07:00', endTime: '19:00' }))).toBeNull()
    expect(shiftProblem(day({ flexible: true, startTime: '09:00', endTime: '16:00' }))).toBe('error.shift.window-short')
    expect(shiftProblem(day({ flexible: true, startTime: '20:00', endTime: '06:00' }))).toBe('error.shift.flexible-window')
  })

  it('notices a full day nobody can reach, and still lets it be saved', () => {
    const nineToFive = day({ startTime: '09:00', endTime: '17:00' })
    expect(unreachableFullDay(nineToFive)).toEqual({ worked: '7', full: '8' })
    expect(shiftProblem(nineToFive)).toBeNull()
    expect(unreachableFullDay(day())).toBeNull()
    expect(unreachableFullDay(day({ endTime: '17:00', fullHours: '7' }))).toBeNull()
    expect(unreachableFullDay(day({ endTime: '17:00', breakMinutes: '0' }))).toBeNull()
    expect(unreachableFullDay(day({ endTime: '17:59' }))).not.toBeNull()
    expect(unreachableFullDay(day({ startTime: '22:00', endTime: '06:00', breakMinutes: '30', fullHours: '7.5' }))).toBeNull()
    expect(unreachableFullDay(day({ startTime: '22:00', endTime: '06:00', breakMinutes: '30' }))).toEqual({ worked: '7.5', full: '8' })
    // the break only comes out of the time beyond the half day
    expect(unreachableFullDay(day({ endTime: '13:30', fullHours: '5' }))).toEqual({ worked: '4', full: '5' })
    expect(unreachableFullDay(day({ flexible: true }))).toBeNull()
    expect(unreachableFullDay(day({ fullHours: '' }))).toBeNull()
  })

  it('says how late someone can come and still have a full day', () => {
    // the grace, when the shift gives exactly the full day
    expect(latestFullDay(day())).toEqual({ until: '09:10', from: '09:11' })
    expect(latestFullDay(day({ lateGrace: '0' }))).toEqual({ until: '09:00', from: '09:01' })
    // the spare hour, when the full day is set lower
    expect(latestFullDay(day({ fullHours: '7' }))).toEqual({ until: '10:00', from: '10:01' })
    expect(latestFullDay(day({ fullHours: '7.9' }))).toEqual({ until: '09:10', from: '09:11' })
    expect(latestFullDay(day({ startTime: '23:30', endTime: '08:30', fullHours: '7' }))).toEqual({ until: '00:30', from: '00:31' })
    // nothing to say: flexible hours, a full day nobody reaches, an unfinished form, a grace longer than the half day
    expect(latestFullDay(day({ flexible: true }))).toBeNull()
    expect(latestFullDay(day({ endTime: '17:00' }))).toBeNull()
    expect(latestFullDay(day({ lateGrace: '' }))).toBeNull()
    expect(latestFullDay(day({ halfHours: '8' }))).toBeNull()
    expect(latestFullDay(day({ halfHours: '6', lateGrace: '200' }))).toBeNull()
  })

  it('builds the request, with no grace for a flexible shift', () => {
    expect(shiftBody(day({ fullHours: '7.5', halfHours: '3.5' }), 3)).toEqual({
      name: 'General',
      code: 'G',
      flexible: false,
      startTime: '09:00',
      endTime: '18:00',
      breakMinutes: 60,
      fullDayMinutes: 450,
      halfDayMinutes: 210,
      lateGraceMinutes: 10,
      earlyGraceMinutes: 10,
      version: 3,
    })
    expect(shiftBody(day({ flexible: true, lateGrace: '15', earlyGrace: '15' })).lateGraceMinutes).toBe(0)
  })

  it('sends the day new hours start from only when one was chosen', () => {
    expect(shiftBody(day({ appliesFrom: '2027-01-05' }), 2).appliesFrom).toBe('2027-01-05')
    expect(shiftBody(day(), 2).appliesFrom).toBeUndefined()
  })

  it('fills the form from a shift, cutting seconds off the times', () => {
    const form = fromShift({ id: 'a', version: 1, name: 'Night', code: 'N', flexible: false, startTime: '22:00:00', endTime: '06:00', crossesMidnight: true, breakMinutes: 30, fullDayMinutes: 450, halfDayMinutes: 225, lateGraceMinutes: 10, earlyGraceMinutes: 5, active: true })
    expect(form).toMatchObject({ startTime: '22:00', endTime: '06:00', fullHours: '7.5', halfHours: '3.75', earlyGrace: '5' })
  })
})
