import type { TFunction } from 'i18next'
import type { components } from '../../api/schema'
import { formatDate, type DateFormat } from '../company/format'
import { weekdayText } from '../attendance/punchValues'
import { daysText } from './leaveValues'

export type Kind = components['schemas']['MyLeaveKind']
export type LeaveView = components['schemas']['LeaveRequestView']
export type LeaveAsk = components['schemas']['LeaveAsk']
export type Preview = components['schemas']['LeavePreview']
export type Part = LeaveAsk['fromPart']

export const statusVariant: Record<LeaveView['status'], 'warning' | 'info' | 'success' | 'destructive' | 'secondary'> = {
  WAITING: 'warning',
  SENT_BACK: 'info',
  APPROVED: 'success',
  REJECTED: 'destructive',
  WITHDRAWN: 'secondary',
  CANCELLED: 'secondary',
}

export type AskValues = { leaveTypeId: string; from: string; to: string; fromPart: Part; toPart: Part; reason: string }

export const blankAsk = (): AskValues => ({ leaveTypeId: '', from: '', to: '', fromPart: 'FULL', toPart: 'FULL', reason: '' })

/** Moves the last day along when it would lie before the first, and drops a half that does not fit the dates any more. */
export function withDates(v: AskValues, patch: Partial<Pick<AskValues, 'from' | 'to'>>): AskValues {
  const next = { ...v, ...patch }
  if (patch.from !== undefined && (!next.to || next.to < next.from || v.from === v.to)) next.to = next.from
  if ((next.from === next.to) !== (v.from === v.to)) return { ...next, fromPart: 'FULL', toPart: 'FULL' }
  return next
}

/** What the server is asked; null while the kind or a date is missing. */
export function askBody(v: AskValues, halfDays: boolean): LeaveAsk | null {
  if (!v.leaveTypeId || !v.from || !v.to) return null
  return { ...v, reason: v.reason.trim(), fromPart: halfDays ? v.fromPart : 'FULL', toPart: halfDays ? v.toPart : 'FULL' }
}

export const reasonOk = (reason: string) => reason.trim().length >= 3 && reason.trim().length <= 500

const day = (date: string, format: DateFormat) => `${weekdayText(date)} ${formatDate(date, format)}`

/** "Thu 05/11/2026 (first half)", or "… – …" for several days. */
export function datesText(t: TFunction, l: { from: string; to: string; fromPart?: Part; toPart?: Part }, format: DateFormat): string {
  const half = (part?: Part) => (part && part !== 'FULL' ? ` (${t(`leave.mine.half.${part}`)})` : '')
  if (l.from === l.to) return day(l.from, format) + half(l.fromPart)
  return `${day(l.from, format)}${half(l.fromPart)} – ${day(l.to, format)}${half(l.toPart)}`
}

/** Why a request is not possible, with the date or number the server gave. */
export function problemText(t: TFunction, code: string, items: string[], format: DateFormat): string {
  const item = items[0] ?? ''
  const isDate = /^\d{4}-\d\d-\d\d$/.test(item)
  const number = Number(item)
  return t(`error.${code}`, {
    defaultValue: t('error.unknown'),
    value: isDate ? formatDate(item, format) : item,
    ...(item !== '' && !isDate && Number.isFinite(number) ? { count: number, days: daysText(t, number) } : {}),
  })
}
