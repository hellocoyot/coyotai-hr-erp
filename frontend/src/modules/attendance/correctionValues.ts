import type { components } from '../../api/schema'
import { addDays } from './punchValues'

export type CorrectionDay = components['schemas']['CorrectionDay']
export type CorrectionRequest = components['schemas']['CorrectionRequest']
export type Effect = 'REMOVE_MARKS' | 'PRESENT' | 'HALF_DAY'

export type NewPunchRow = { kind: 'IN' | 'OUT'; time: string }

export type CorrectionValues = {
  date: string
  type: 'CORRECTION' | 'REGULARIZATION'
  effect: Effect
  reason: string
  add: NewPunchRow[]
  remove: string[]
}

export const blankCorrection = (date: string): CorrectionValues => ({ date, type: 'CORRECTION', effect: 'REMOVE_MARKS', reason: '', add: [], remove: [] })

/**
 * The date a typed time is on, as the server picks it: a punch-out just after midnight (after a night shift a punch-in
 * too) is on the next date, and a punch-in before a shift that starts at midnight is on the date before.
 */
export function dateOfTime(
  day: Pick<CorrectionDay, 'date' | 'nextMorningUntil' | 'outNextMorningUntil' | 'inEveningBeforeFrom'>,
  { kind, time }: NewPunchRow,
): string {
  const until = kind === 'IN' ? day.nextMorningUntil : day.outNextMorningUntil
  if (until && time <= until) return addDays(day.date, 1)
  return kind === 'IN' && day.inEveningBeforeFrom && time >= day.inEveningBeforeFrom ? addDays(day.date, -1) : day.date
}

/** The translation key of the first thing wrong with a request, or "" when it can be sent. */
export function correctionProblem(v: CorrectionValues): string {
  if (!v.date) return 'error.correction.fields'
  if (v.type === 'CORRECTION') {
    if (v.add.some((p) => !p.time)) return 'error.correction.fields'
    if (v.add.length === 0 && v.remove.length === 0) return 'error.correction.nothing'
  }
  return v.reason.trim().length < 10 ? 'error.correction.reason' : ''
}

/** What is sent to the server: a regularization carries no punches, a correction no effect. */
export function correctionBody(v: CorrectionValues) {
  const correction = v.type === 'CORRECTION'
  return {
    date: v.date,
    type: v.type,
    effect: correction ? undefined : v.effect,
    reason: v.reason.trim(),
    add: correction ? v.add : [],
    remove: correction ? v.remove : [],
  }
}
