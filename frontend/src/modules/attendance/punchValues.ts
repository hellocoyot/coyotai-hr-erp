import type { components } from '../../api/schema'
import type { TimeFormat } from '../company/format'

export type PunchView = components['schemas']['PunchView']

/** The clock of a moment in a time zone (the branch's, not the phone's), for example "09:05" or "9:05 AM". */
export function clockText(instant: string | Date, zone: string, format: TimeFormat, withSeconds = false): string {
  const value = typeof instant === 'string' ? new Date(instant) : instant
  const parts = new Intl.DateTimeFormat(format === 'H24' ? 'en-GB' : 'en-US', {
    timeZone: zone,
    hour: format === 'H24' ? '2-digit' : 'numeric',
    minute: '2-digit',
    second: withSeconds ? '2-digit' : undefined,
    hourCycle: format === 'H24' ? 'h23' : 'h12',
  }).format(value)
  // Newer browsers put a narrow no-break space before AM / PM.
  return parts.replace(/[  ]/g, ' ')
}

/** The next punch to offer: "in" first, then "out", then "in" again. Cancelled punches do not count. */
export function nextKind(punches: Pick<PunchView, 'kind' | 'cancelled'>[]): 'IN' | 'OUT' {
  const counted = punches.filter((p) => !p.cancelled)
  return counted.length > 0 && counted[counted.length - 1].kind === 'IN' ? 'OUT' : 'IN'
}

/** A date written as 2026-12-31, moved by some days (the calendar day, never the clock). */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10)
}

/** The name of a date's weekday, for example "Thu" or "Thursday". */
export function weekdayText(date: string, weekday: 'short' | 'long' = 'short'): string {
  return new Date(`${date}T00:00:00`).toLocaleDateString(undefined, { weekday })
}

/** Punches with the latest one on top. Two made in the same second keep the later one on top too. */
export function newestFirst<T extends Pick<PunchView, 'punchedAt'>>(punches: T[]): T[] {
  return punches
    .map((p, i) => ({ p, i }))
    .sort((a, b) => Date.parse(b.p.punchedAt) - Date.parse(a.p.punchedAt) || b.i - a.i)
    .map(({ p }) => p)
}

/** Punches by the day they belong to, the newest day first. */
export function byDay<T extends Pick<PunchView, 'businessDate'>>(punches: T[]): [string, T[]][] {
  const days = new Map<string, T[]>()
  for (const p of punches) days.set(p.businessDate, [...(days.get(p.businessDate) ?? []), p])
  return [...days].sort(([a], [b]) => (a < b ? 1 : -1))
}

/** The first in and the last out of a day, and how many punches count. As on the server, there is no last out while the last punch is an in. */
export function punchSpan<T extends Pick<PunchView, 'kind' | 'punchedAt' | 'cancelled'>>(punches: T[]): { firstIn?: T; lastOut?: T; count: number } {
  const counted = newestFirst(punches.filter((p) => !p.cancelled))
  return { firstIn: counted.findLast((p) => p.kind === 'IN'), lastOut: counted[0]?.kind === 'OUT' ? counted[0] : undefined, count: counted.length }
}

/** The translation key for why the phone gave no location (codes of GeolocationPositionError). */
export function locationProblem(code: number | undefined): string {
  if (code === 1) return 'time.punch.gps.denied'
  if (code === 3) return 'time.punch.gps.timeout'
  if (code === undefined) return 'time.punch.gps.unsupported'
  return 'time.punch.gps.unavailable'
}

export type Place = { latitude: number; longitude: number; accuracyMetres: number }

/** Asks the phone where it is, once, as exactly as it can. */
export function whereAmI(): Promise<Place> {
  return new Promise((resolve, reject) => {
    if (!('geolocation' in navigator)) {
      reject(new Error(locationProblem(undefined)))
      return
    }
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ latitude: p.coords.latitude, longitude: p.coords.longitude, accuracyMetres: p.coords.accuracy }),
      (e) => reject(new Error(locationProblem(e.code))),
      { enableHighAccuracy: true, timeout: 20_000, maximumAge: 0 },
    )
  })
}

export type AddValues = { employeeId: string; kind: 'IN' | 'OUT'; date: string; time: string; reason: string }

export const blankAdd = (date: string): AddValues => ({ employeeId: '', kind: 'IN', date, time: '', reason: '' })

/** What is wrong with HR's new punch, as a translation key; nothing when it can be sent. */
export function addProblem(v: AddValues): string | undefined {
  if (!v.employeeId) return 'time.punch.hr.problem.person'
  if (!v.date || !v.time) return 'time.punch.hr.problem.when'
  if (v.reason.trim().length < 3) return 'error.punch.reason'
  return undefined
}

/** What is wrong with a cancel reason, as a translation key. */
export function cancelProblem(reason: string): string | undefined {
  return reason.trim().length < 3 ? 'error.punch.reason' : undefined
}

/** Office networks as the person typed them: one entry to a line, for the box. */
export function networkLines(text: string): string {
  return text.split(/[\s,;]+/).filter(Boolean).join('\n')
}

/** The list shows at most 31 days at a time, and the first day must not come after the last. */
export function rangeOk(from: string, to: string): boolean {
  return !!from && !!to && from <= to && addDays(from, 30) >= to
}

/** Today as the phone's calendar shows it, written 2026-12-31. */
export function todayText(now: Date = new Date()): string {
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
}
