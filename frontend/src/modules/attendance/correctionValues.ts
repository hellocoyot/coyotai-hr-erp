import type { components } from '../../api/schema'

export type CorrectionDay = components['schemas']['CorrectionDay']
export type CorrectionRequest = components['schemas']['CorrectionRequest']
export type Effect = 'REMOVE_MARKS' | 'PRESENT' | 'HALF_DAY'

export type NewPunchRow = { kind: 'IN' | 'OUT'; time: string; nextDay: boolean }

export type CorrectionValues = {
  date: string
  type: 'CORRECTION' | 'REGULARIZATION'
  effect: Effect
  reason: string
  add: NewPunchRow[]
  remove: string[]
}

export const blankCorrection = (date: string): CorrectionValues => ({ date, type: 'CORRECTION', effect: 'REMOVE_MARKS', reason: '', add: [], remove: [] })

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
