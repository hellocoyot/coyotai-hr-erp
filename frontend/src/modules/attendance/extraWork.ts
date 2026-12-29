import { useQueryClient } from '@tanstack/react-query'
import type { TFunction } from 'i18next'
import { errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { type DateFormat, formatDate, type TimeFormat } from '../company/format'
import { minutesText } from './attendanceValues'
import { weekdayText } from './punchValues'
import { shiftClock } from './shiftValues'

export type ExtraWork = components['schemas']['ExtraWorkView']
export type ExtraWorkKind = ExtraWork['kind']
export type ExtraWorkStatus = ExtraWork['status']

export const KINDS: ExtraWorkKind[] = ['OVERTIME', 'EXTRA_SHIFT', 'DAY_OFF']

/** How each status looks; the keys are also the choices of the filter, in this order. */
export const statusLooks: Record<ExtraWorkStatus, 'success' | 'warning' | 'info' | 'secondary' | 'destructive' | 'outline'> = {
  WAITING: 'warning',
  ACCEPTED: 'info',
  IN_PROGRESS: 'info',
  TO_CONFIRM: 'warning',
  CONFIRMED: 'success',
  REJECTED: 'destructive',
  WORKED: 'secondary',
  NOT_WORKED: 'outline',
  MISSING_PUNCH: 'destructive',
  DECLINED: 'outline',
  NO_ANSWER: 'outline',
  DAY_CHANGED: 'outline',
  CANCELLED: 'outline',
}
export const STATUSES = Object.keys(statusLooks) as ExtraWorkStatus[]

/** "Overtime", "Work on a day off", or "Extra shift Night". */
export const kindText = (t: TFunction, work: Pick<ExtraWork, 'kind' | 'shiftName'>) =>
  work.kind === 'EXTRA_SHIFT' && work.shiftName ? t('time.extra.shiftNamed', { name: work.shiftName }) : t(`time.extra.kind.${work.kind}`)

/** "18:00 to 21:00"; a time after midnight says that it is on the next day. */
export function hoursOf(t: TFunction, work: { date: string; startsAt: string; endsAt: string }, format: TimeFormat): string {
  const one = (at: string) => {
    const time = shiftClock(at.slice(11), format)
    return at.slice(0, 10) > work.date ? t('time.extra.nextDay', { time }) : time
  }
  return t('time.extra.hours', { from: one(work.startsAt), to: one(work.endsAt) })
}

/** "Wed 30/12/2026 · 18:00 to 21:00" */
export const planOf = (t: TFunction, work: { date: string; startsAt: string; endsAt: string }, dateFormat: DateFormat, timeFormat: TimeFormat) =>
  `${weekdayText(work.date)} ${formatDate(work.date, dateFormat)} · ${hoursOf(t, work, timeFormat)}`

/** What the work comes to: "2h 00m overtime", "1 shift, 8h 00m", or the hours of a day off. */
export function resultOf(t: TFunction, work: ExtraWork): string {
  if (work.kind === 'DAY_OFF') return minutesText(work.countedMinutes)
  return work.countsAs === 'OVERTIME'
    ? t('time.extra.overtime', { time: minutesText(work.overtimeMinutes) })
    : t(`time.extra.part.${work.part}`, { time: minutesText(work.workedMinutes) })
}

/** One line for a day: "Overtime: 2h 00m overtime, waiting to be confirmed". */
export function extraText(t: TFunction, work: ExtraWork): string {
  const status = t(`time.extra.status.${work.status}`)
  if (work.state !== 'WORKED') return t('time.extra.line', { kind: kindText(t, work), status })
  return t('time.extra.lineResult', { kind: kindText(t, work), result: resultOf(t, work), status })
}

/** A refusal of the server, with the values its text needs. */
export class ExtraWorkRefused extends Error {
  items: string[]
  constructor(error: unknown) {
    super(errorCode(error))
    this.items = (error as { items?: string[] } | undefined)?.items ?? []
  }
}

export const refusal = (t: TFunction, error: Error | null) =>
  error ? t(`error.${error.message}`, { minutes: error instanceof ExtraWorkRefused ? error.items[0] : '', defaultValue: t('error.check') }) : ''

/** After a change: the lists, the opened request, the days and my own pages. */
export function useExtraWorkChanged() {
  const client = useQueryClient()
  return () => Promise.all([['attendance'], ['extra-work'], ['me'], ['approvals']].map((queryKey) => client.invalidateQueries({ queryKey })))
}
