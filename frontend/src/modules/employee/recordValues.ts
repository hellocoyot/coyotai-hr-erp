import { z } from 'zod'
import type { components } from '../../api/schema'

export type PersonRecordView = components['schemas']['PersonRecordView']
export type RecordRequest = components['schemas']['RecordRequest']
export type Kind = 'DISCIPLINARY' | 'PERFORMANCE'

export const RATINGS = ['OUTSTANDING', 'EXCEEDS', 'MEETS', 'NEEDS_IMPROVEMENT'] as const

const DATE = /^\d{4}-\d{2}-\d{2}$/

export type RecordFormValues = {
  date: string
  title: string
  details: string
  reviewPeriod: string
  rating: string
}

export const blankRecord = (today: string): RecordFormValues => ({ date: today, title: '', details: '', reviewPeriod: '', rating: '' })

export const fromRecord = (r: PersonRecordView): RecordFormValues => ({
  date: r.date,
  title: r.title,
  details: r.details ?? '',
  reviewPeriod: r.reviewPeriod ?? '',
  rating: r.rating ?? '',
})

/** The latest day an entry may carry: a few days ahead of today, as on the server. */
export function latestDate(today: string): string {
  const [year, month, day] = today.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day + 7)).toISOString().slice(0, 10)
}

/** Checks run before sending. Messages are translation keys; the server checks everything again. */
export function buildRecordSchema(today: string) {
  const latest = latestDate(today)
  return z.object({
    date: z.string().refine((v) => DATE.test(v) && v >= '1950-01-01' && v <= latest, 'employees.records.errors.date'),
    title: z.string().trim().min(1, 'employees.errors.required').max(200, 'employees.records.errors.long'),
    details: z.string().max(4000, 'employees.records.errors.long'),
    reviewPeriod: z.string().max(100, 'employees.records.errors.long'),
    rating: z.string(),
  })
}

const orUndefined = (value: string) => (value.trim() === '' ? undefined : value.trim())

export function toRecordRequest(kind: Kind, v: RecordFormValues, version?: number): RecordRequest {
  return {
    date: v.date,
    title: v.title.trim(),
    details: orUndefined(v.details),
    reviewPeriod: kind === 'PERFORMANCE' ? orUndefined(v.reviewPeriod) : undefined,
    rating: kind === 'PERFORMANCE' && v.rating ? (v.rating as RecordRequest['rating']) : undefined,
    version,
  }
}
