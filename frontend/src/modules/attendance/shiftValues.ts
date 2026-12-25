import type { TFunction } from 'i18next'
import type { components } from '../../api/schema'
import { formatTime, type TimeFormat } from '../company/format'

export type ShiftView = components['schemas']['ShiftView']

export type ShiftFormValues = {
  name: string
  code: string
  flexible: boolean
  startTime: string
  endTime: string
  breakMinutes: string
  fullHours: string
  halfHours: string
  lateGrace: string
  earlyGrace: string
  /** The day changed hours start to count from (a change of an existing shift); empty for none. */
  appliesFrom: string
}

export const blankShift = (): ShiftFormValues => ({
  name: '',
  code: '',
  flexible: false,
  startTime: '09:00',
  endTime: '18:00',
  breakMinutes: '60',
  fullHours: '8',
  halfHours: '4',
  lateGrace: '10',
  earlyGrace: '10',
  appliesFrom: '',
})

/** A time from the server ("09:00:00" or "09:00") as the "HH:mm" a time box needs. */
export const clock = (time: string) => time.slice(0, 5)

/** A shift's time the way the company writes times: "09:00" or "9:00 AM". */
export function shiftClock(time: string, format: TimeFormat): string {
  const [hours, minutes] = time.split(':').map(Number)
  return formatTime(new Date(2000, 0, 1, hours, minutes), format)
}

/** 450 minutes as "7.5" hours, 480 as "8". */
export const hoursText = (minutes: number) => String(Math.round((minutes / 60) * 100) / 100)

export function fromShift(s: ShiftView): ShiftFormValues {
  return {
    name: s.name,
    code: s.code,
    flexible: s.flexible,
    startTime: clock(s.startTime),
    endTime: clock(s.endTime),
    breakMinutes: String(s.breakMinutes),
    fullHours: hoursText(s.fullDayMinutes),
    halfHours: hoursText(s.halfDayMinutes),
    lateGrace: String(s.lateGraceMinutes),
    earlyGrace: String(s.earlyGraceMinutes),
    appliesFrom: '',
  }
}

/** Hours typed as 8 or 7.5 (a comma also works) as whole minutes; null when it is not a positive number. */
export function minutesOfHours(text: string): number | null {
  const value = Number(text.trim().replace(',', '.'))
  if (!text.trim() || !Number.isFinite(value) || value <= 0) return null
  return Math.round(value * 60)
}

function wholeMinutes(text: string): number | null {
  const value = Number(text.trim())
  return text.trim() !== '' && Number.isInteger(value) && value >= 0 ? value : null
}

/** Minutes from the start to the end on the clock; past midnight when the end is earlier. */
export function spanMinutes(start: string, end: string): number {
  const at = (time: string) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5))
  const span = at(end) - at(start)
  return span <= 0 ? span + 24 * 60 : span
}

export const crossesMidnight = (v: Pick<ShiftFormValues, 'flexible' | 'startTime' | 'endTime'>) => !v.flexible && !!v.startTime && !!v.endTime && v.endTime < v.startTime

/** The first problem with the typed values, as a translation key, or null. The server checks everything again. */
export function shiftProblem(v: ShiftFormValues): string | null {
  if (!v.name.trim() || v.name.trim().length > 100) return 'error.shift.name'
  if (!v.code.trim() || v.code.trim().length > 20) return 'error.shift.code'
  if (!v.startTime || !v.endTime) return 'error.shift.times'
  const full = minutesOfHours(v.fullHours)
  const half = minutesOfHours(v.halfHours)
  const rest = wholeMinutes(v.breakMinutes)
  const late = wholeMinutes(v.lateGrace)
  const early = wholeMinutes(v.earlyGrace)
  if (rest === null || late === null || early === null || rest > 240 || late > 240 || early > 240) return 'error.shift.minutes'
  if (full === null || half === null || half < 15 || full > 24 * 60 || half >= full) return 'error.shift.hours'
  const span = spanMinutes(v.startTime, v.endTime)
  if (v.flexible) {
    if (v.startTime >= v.endTime) return 'error.shift.flexible-window'
    if (span < full + rest) return 'error.shift.window-short'
  } else {
    if (v.startTime === v.endTime) return 'error.shift.times'
    if (rest >= span) return 'error.shift.break-long'
  }
  return null
}

/**
 * A fixed shift whose full day cannot be reached by coming and leaving on time: the hours it gives and the hours a full
 * day needs, for a warning. Null when it can be reached. Counts the break as the server does (DayCalculator): only out
 * of the time beyond the half day.
 */
export function unreachableFullDay(v: ShiftFormValues): { worked: string; full: string } | null {
  const full = minutesOfHours(v.fullHours)
  const half = minutesOfHours(v.halfHours)
  const rest = wholeMinutes(v.breakMinutes)
  if (v.flexible || !v.startTime || !v.endTime || v.startTime === v.endTime || full === null || half === null || rest === null) return null
  const span = spanMinutes(v.startTime, v.endTime)
  const worked = span - Math.min(rest, Math.max(0, span - half))
  return worked < full ? { worked: hoursText(worked), full: hoursText(full) } : null
}

export function shiftBody(v: ShiftFormValues, version?: number) {
  return {
    name: v.name.trim(),
    code: v.code.trim(),
    flexible: v.flexible,
    startTime: v.startTime,
    endTime: v.endTime,
    breakMinutes: Number(v.breakMinutes),
    fullDayMinutes: minutesOfHours(v.fullHours) ?? 0,
    halfDayMinutes: minutesOfHours(v.halfHours) ?? 0,
    lateGraceMinutes: v.flexible ? 0 : Number(v.lateGrace),
    earlyGraceMinutes: v.flexible ? 0 : Number(v.earlyGrace),
    version,
    appliesFrom: v.appliesFrom || undefined,
  }
}

/** One line describing a shift: its times, or its window for a flexible one. */
export function describeShift(t: TFunction, s: Pick<ShiftView, 'flexible' | 'startTime' | 'endTime' | 'crossesMidnight'>) {
  const times = `${clock(s.startTime)}–${clock(s.endTime)}`
  if (s.flexible) return t('time.shifts.windowLine', { times })
  return s.crossesMidnight ? t('time.shifts.nightLine', { times }) : times
}
