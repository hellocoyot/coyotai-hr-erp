import type { TFunction } from 'i18next'
import { errorCode } from '../../api/client'
import { formatDate, type DateFormat } from '../company/format'

/** A refusal of the server, with the values its text needs. */
export class Refused extends Error {
  items: string[]
  constructor(error: unknown) {
    super(errorCode(error))
    this.items = (error as { items?: string[] } | undefined)?.items ?? []
  }
}

/** Why something is not possible, in words. {@code startsOn}: the day attendance starts, for the days before it. */
export const blockedText = (t: TFunction, code: string, startsOn: string | null | undefined, dateFormat: DateFormat) =>
  t(`error.${code}`, { date: startsOn ? formatDate(startsOn, dateFormat) : '', defaultValue: t('error.unknown') })

/** The same for an answer of the server. */
export const refusedText = (t: TFunction, error: Error, dateFormat: DateFormat) =>
  blockedText(t, error.message, error.message === 'attendance.not-started' && error instanceof Refused ? error.items[0] : undefined, dateFormat)
