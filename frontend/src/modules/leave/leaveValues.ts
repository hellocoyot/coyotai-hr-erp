import type { TFunction } from 'i18next'
import { errorCode } from '../../api/client'
import type { components } from '../../api/schema'

export type LeaveType = components['schemas']['LeaveTypeView']
export type LeaveSettings = components['schemas']['LeaveSettingsView']
export type LeavePolicy = components['schemas']['LeavePolicyView']
export type LeavePolicyDetail = components['schemas']['LeavePolicyDetail']
export type LeaveRule = components['schemas']['LeaveRule']
export type Audience = components['schemas']['LeavePolicyAudience']
export type HistoryLine = components['schemas']['LeavePolicyHistoryLine']
export type LeaveCheck = components['schemas']['LeaveCheck']

export const EVERYONE: Audience = { branchIds: [], employmentTypeIds: [], categoryIds: [], gradeIds: [] }

/** A refused change: the server's code, and the names it lists (such as the policies that still use a type). */
export class Refused extends Error {
  items: string[]
  constructor(error: unknown) {
    super(errorCode(error))
    this.items = (error as { items?: string[] } | undefined)?.items ?? []
  }
}

export const refusedText = (t: TFunction, error: Error) =>
  t(`error.${error.message}`, { defaultValue: t('error.check'), items: error instanceof Refused ? error.items.join(', ') : '' })

/** The rule form: numbers as typed, empty for "no limit" or "none". */
export type RuleValues = {
  credit: LeaveRule['credit']
  days: string
  usable: LeaveRule['usable']
  usableMonths: string
  gender: '' | 'MALE' | 'FEMALE'
  minDays: string
  maxDays: string
  halfDays: boolean
  asking: 'ANY' | 'BEFORE' | 'AFTER'
  noticeDays: string
  lateDays: string
  offsCount: boolean
  documentAfterDays: string
  belowZeroDays: string
  carryDays: string
  carryMonths: string
  encashRest: boolean
  encashLimit: string
  encashOnExit: boolean
  compOffValidDays: string
}

const text = (value: number | undefined) => (value === undefined || value === null ? '' : String(value))

export function blankRule(kind: LeaveType['kind']): RuleValues {
  const compOff = kind === 'COMP_OFF'
  return {
    credit: compOff ? 'WORKED' : 'MONTHLY',
    days: '',
    usable: 'FIRST_DAY',
    usableMonths: '',
    gender: '',
    minDays: '0.5',
    maxDays: '',
    halfDays: true,
    asking: 'ANY',
    noticeDays: '',
    lateDays: '',
    offsCount: false,
    documentAfterDays: '',
    belowZeroDays: '0',
    carryDays: '0',
    carryMonths: '',
    encashRest: false,
    encashLimit: '',
    encashOnExit: false,
    compOffValidDays: compOff ? '60' : '',
  }
}

export function fromRule(r: LeaveRule): RuleValues {
  return {
    credit: r.credit,
    days: text(r.days),
    usable: r.usable,
    usableMonths: text(r.usableMonths),
    gender: r.gender ?? '',
    minDays: text(r.minDays),
    maxDays: text(r.maxDays),
    halfDays: r.halfDays,
    asking: r.noticeDays > 0 ? 'BEFORE' : r.lateDays > 0 ? 'AFTER' : 'ANY',
    noticeDays: r.noticeDays > 0 ? String(r.noticeDays) : '',
    lateDays: r.lateDays > 0 ? String(r.lateDays) : '',
    offsCount: r.offsCount,
    documentAfterDays: text(r.documentAfterDays),
    belowZeroDays: text(r.belowZeroDays),
    carryDays: text(r.carryDays),
    carryMonths: text(r.carryMonths),
    encashRest: r.encashRest,
    encashLimit: text(r.encashLimit),
    encashOnExit: r.encashOnExit,
    compOffValidDays: text(r.compOffValidDays),
  }
}

/** Credited through the year, so it has a balance to carry forward; the others are given for a case or earned by work. */
export const isPeriodic = (credit: LeaveRule['credit']) => credit === 'MONTHLY' || credit === 'QUARTERLY' || credit === 'YEARLY'

/** A typed number of days (a comma also works); NaN when it is not a number. */
const num = (typed: string) => (typed.trim() === '' ? NaN : Number(typed.trim().replace(',', '.')))
const halves = (value: number, least: number) => value >= least && value <= 366 && Number.isInteger(value * 2)
const whole = (value: number, least: number, most: number) => Number.isInteger(value) && value >= least && value <= most

/** The first problem with the typed rule, as a translation key, or null. The server checks everything again. */
export function ruleProblem(v: RuleValues): string | null {
  const step = (value: number) => halves(value, 0.5) && (v.halfDays || Number.isInteger(value))
  if (v.credit !== 'WORKED' && !halves(num(v.days), 0.5)) return 'error.leave-rule.days'
  if (v.credit === 'WORKED' && !whole(num(v.compOffValidDays), 1, 366)) return 'error.leave-rule.expiry'
  if (v.usable === 'AFTER_MONTHS' && !whole(num(v.usableMonths), 1, 60)) return 'error.leave-rule.months'
  if (!step(num(v.minDays)) || (v.maxDays.trim() !== '' && (!step(num(v.maxDays)) || num(v.maxDays) < num(v.minDays)))) return 'error.leave-rule.request-days'
  if (v.asking !== 'ANY' && !whole(num(v.asking === 'BEFORE' ? v.noticeDays : v.lateDays), 1, 365)) return 'error.leave-rule.notice'
  if (v.documentAfterDays.trim() !== '' && !whole(num(v.documentAfterDays), 0, 365)) return 'error.leave-rule.document'
  if (isPeriodic(v.credit)) {
    if (!halves(num(v.belowZeroDays), 0) || !halves(num(v.carryDays), 0)) return 'error.leave-rule.year-end'
    if (num(v.carryDays) > 0 && v.carryMonths.trim() !== '' && !whole(num(v.carryMonths), 1, 12)) return 'error.leave-rule.year-end'
    if (v.encashRest && v.encashLimit.trim() !== '' && !halves(num(v.encashLimit), 0.5)) return 'error.leave-rule.year-end'
  }
  return null
}

/** What is sent. Values that do not apply to the chosen kind of credit are left empty. */
export function ruleBody(v: RuleValues): LeaveRule {
  const maybe = (typed: string) => (typed.trim() === '' ? undefined : num(typed))
  const periodic = isPeriodic(v.credit)
  return {
    credit: v.credit,
    days: v.credit === 'WORKED' ? undefined : num(v.days),
    usable: v.usable,
    usableMonths: v.usable === 'AFTER_MONTHS' ? num(v.usableMonths) : undefined,
    gender: v.gender || undefined,
    minDays: num(v.minDays),
    maxDays: maybe(v.maxDays),
    halfDays: v.halfDays,
    noticeDays: v.asking === 'BEFORE' ? num(v.noticeDays) : 0,
    lateDays: v.asking === 'AFTER' ? num(v.lateDays) : 0,
    offsCount: v.offsCount,
    documentAfterDays: maybe(v.documentAfterDays),
    belowZeroDays: periodic ? num(v.belowZeroDays) : 0,
    carryDays: periodic ? num(v.carryDays) : 0,
    carryMonths: periodic && num(v.carryDays) > 0 ? maybe(v.carryMonths) : undefined,
    encashRest: periodic && v.encashRest,
    encashLimit: periodic && v.encashRest ? maybe(v.encashLimit) : undefined,
    encashOnExit: periodic && v.encashOnExit,
    compOffValidDays: v.credit === 'WORKED' ? num(v.compOffValidDays) : undefined,
  }
}

export const daysText = (t: TFunction, days: number) => t('leave.days', { count: days })

/** A rule in short sentences, for the list of a policy. */
export function describeRule(t: TFunction, r: LeaveRule): string[] {
  const lines = [r.credit === 'WORKED' ? t('leave.line.WORKED', { days: daysText(t, r.compOffValidDays ?? 0) }) : t(`leave.line.${r.credit}`, { days: daysText(t, r.days ?? 0) })]
  if (r.usable === 'AFTER_MONTHS') lines.push(t('leave.line.AFTER_MONTHS', { count: r.usableMonths }))
  if (r.usable === 'AFTER_CONFIRMATION') lines.push(t('leave.line.AFTER_CONFIRMATION'))
  if (r.gender) lines.push(t(`leave.line.${r.gender}`))
  if (r.maxDays) lines.push(t('leave.line.max', { days: daysText(t, r.maxDays) }))
  if (!r.halfDays) lines.push(t('leave.line.noHalfDays'))
  if (r.noticeDays > 0) lines.push(t('leave.line.notice', { days: daysText(t, r.noticeDays) }))
  if (r.lateDays > 0) lines.push(t('leave.line.late', { days: daysText(t, r.lateDays) }))
  if (r.offsCount) lines.push(t('leave.line.offsCount'))
  if (r.documentAfterDays !== undefined && r.documentAfterDays !== null) lines.push(t('leave.line.document', { days: daysText(t, r.documentAfterDays) }))
  if (r.belowZeroDays > 0) lines.push(t('leave.line.belowZero', { days: daysText(t, r.belowZeroDays) }))
  if (isPeriodic(r.credit)) {
    lines.push(r.carryDays > 0 ? t(r.carryMonths ? 'leave.line.carryMonths' : 'leave.line.carry', { days: daysText(t, r.carryDays), count: r.carryMonths }) : t('leave.line.noCarry'))
    const encash = r.carryDays > 0 ? 'leave.line.encashAbove' : 'leave.line.encash'
    if (r.encashRest) lines.push(r.encashLimit ? t(`${encash}Limit`, { days: daysText(t, r.encashLimit) }) : t(encash))
    if (r.encashOnExit) lines.push(t('leave.line.encashOnExit'))
  }
  return lines
}

/** One changed value of the history in words: yes and no, translated choices, and "none" for empty. */
export function changedValue(t: TFunction, field: string, value: string | undefined | null): string {
  if (value === undefined || value === null) return t(['branches', 'employmentTypes', 'categories', 'grades'].includes(field) ? 'leave.history.all' : 'leave.history.none')
  if (value === 'true' || value === 'false') return t(`leave.history.${value}`)
  if (['credit', 'usable', 'gender'].includes(field)) return t(`leave.choice.${value}`)
  return value
}
