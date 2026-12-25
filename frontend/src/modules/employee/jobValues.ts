import { z } from 'zod'
import type { components } from '../../api/schema'

export type JobDetails = components['schemas']['JobDetails']
export type JobView = components['schemas']['JobView']
export type JobRequest = components['schemas']['JobRequest']
export type PayView = components['schemas']['PayView']

export const STATUSES = ['ACTIVE', 'ON_NOTICE', 'EXITED'] as const

const DATE = /^\d{4}-\d{2}-\d{2}$/
const EARLIEST = '1950-01-01'

export type JobFormValues = {
  effectiveFrom: string
  dateOfJoining: string
  designationId: string
  departmentId: string
  locationId: string
  employmentTypeId: string
  employmentStatus: string
  categoryId: string
  gradeId: string
  reportingManagerId: string
  probationMonths: string
  confirmationDate: string
  contractEndDate: string
  noticePeriodDays: string
  reason: string
}

export const blankJob = (today: string): JobFormValues => ({
  effectiveFrom: today,
  dateOfJoining: today,
  designationId: '',
  departmentId: '',
  locationId: '',
  employmentTypeId: '',
  employmentStatus: 'ACTIVE',
  categoryId: '',
  gradeId: '',
  reportingManagerId: '',
  probationMonths: '',
  confirmationDate: '',
  contractEndDate: '',
  noticePeriodDays: '',
  reason: '',
})

/** Joining date plus whole months, as the server works it out (a 31st falls back to the month's last day). */
export function confirmationFrom(joining: string, months: number): string {
  if (!DATE.test(joining) || !Number.isInteger(months) || months < 0) return ''
  const [year, month, day] = joining.split('-').map(Number)
  const target = new Date(Date.UTC(year, month - 1 + months, 1))
  const last = new Date(Date.UTC(target.getUTCFullYear(), target.getUTCMonth() + 1, 0)).getUTCDate()
  target.setUTCDate(Math.min(day, last))
  return target.toISOString().slice(0, 10)
}

/** Checks run before sending. Messages are translation keys; the server checks everything again. */
export function buildJobSchema(today: string) {
  const whole = (max: number) =>
    z.string().trim().refine((v) => v === '' || (/^\d+$/.test(v) && Number(v) <= max), 'employees.job.errors.number')
  const optionalDate = z.string().refine((v) => v === '' || DATE.test(v), 'employees.errors.date')
  const latest = `${Number(today.slice(0, 4)) + 5}${today.slice(4)}`
  const dated = z.string().refine((v) => DATE.test(v) && v >= EARLIEST && v <= latest, 'employees.job.errors.dateRange')
  const required = z.string().min(1, 'employees.errors.required')
  return z
    .object({
      effectiveFrom: dated,
      dateOfJoining: dated,
      designationId: required,
      departmentId: required,
      locationId: required,
      employmentTypeId: required,
      employmentStatus: z.string().refine((v) => (STATUSES as readonly string[]).includes(v), 'employees.errors.required'),
      categoryId: z.string(),
      gradeId: z.string(),
      reportingManagerId: z.string(),
      probationMonths: whole(60),
      confirmationDate: optionalDate,
      contractEndDate: optionalDate,
      noticePeriodDays: whole(365),
      reason: z.string().max(200, 'employees.history.errors.reason'),
    })
    .superRefine((v, context) => {
      if (DATE.test(v.effectiveFrom) && DATE.test(v.dateOfJoining) && v.effectiveFrom < v.dateOfJoining) {
        context.addIssue({ code: 'custom', path: ['effectiveFrom'], message: 'employees.job.errors.effectiveBeforeJoining' })
      }
      if (v.confirmationDate && v.dateOfJoining && v.confirmationDate < v.dateOfJoining) {
        context.addIssue({ code: 'custom', path: ['confirmationDate'], message: 'employees.job.errors.beforeJoining' })
      }
      if (v.contractEndDate && v.dateOfJoining && v.contractEndDate < v.dateOfJoining) {
        context.addIssue({ code: 'custom', path: ['contractEndDate'], message: 'employees.job.errors.beforeJoining' })
      }
    })
}

const orUndefined = (value: string) => (value.trim() === '' ? undefined : value.trim())
const numberOrUndefined = (value: string) => (value.trim() === '' ? undefined : Number(value))

export function toJobRequest(v: JobFormValues): JobRequest {
  return {
    effectiveFrom: v.effectiveFrom,
    dateOfJoining: v.dateOfJoining,
    designationId: v.designationId,
    departmentId: v.departmentId,
    locationId: v.locationId,
    employmentTypeId: v.employmentTypeId,
    employmentStatus: v.employmentStatus as JobRequest['employmentStatus'],
    categoryId: orUndefined(v.categoryId),
    gradeId: orUndefined(v.gradeId),
    reportingManagerId: orUndefined(v.reportingManagerId),
    probationMonths: numberOrUndefined(v.probationMonths),
    confirmationDate: orUndefined(v.confirmationDate),
    contractEndDate: orUndefined(v.contractEndDate),
    noticePeriodDays: numberOrUndefined(v.noticePeriodDays),
    reason: orUndefined(v.reason),
  }
}

/** Today's job (or the next one) as form values, to start a change from. A change starts today by default. */
export function fromJob(details: JobDetails | undefined, today: string): JobFormValues {
  const job = details?.current ?? details?.upcoming
  const blank = blankJob(today)
  if (!job) return { ...blank, dateOfJoining: details?.dateOfJoining ?? today, effectiveFrom: details?.dateOfJoining ?? today }
  return {
    effectiveFrom: today < (details?.dateOfJoining ?? today) ? (details?.dateOfJoining ?? today) : today,
    dateOfJoining: details?.dateOfJoining ?? today,
    designationId: job.designation.id,
    departmentId: job.department.id,
    locationId: job.branch.id,
    employmentTypeId: job.employmentType.id,
    employmentStatus: job.employmentStatus,
    categoryId: job.category?.id ?? '',
    gradeId: job.grade?.id ?? '',
    reportingManagerId: job.reportingManager?.id ?? '',
    probationMonths: job.probationMonths == null ? '' : String(job.probationMonths),
    confirmationDate: job.confirmationDate ?? '',
    contractEndDate: job.contractEndDate ?? '',
    noticePeriodDays: job.noticePeriodDays == null ? '' : String(job.noticePeriodDays),
    reason: '',
  }
}

/** Pay amounts are typed as plain numbers with at most two decimals (the server checks the currency's own limit). */
export function parseAmount(text: string): number | undefined {
  const clean = text.trim().replace(/,/g, '')
  if (!/^\d+(\.\d{1,4})?$/.test(clean)) return undefined
  const value = Number(clean)
  return value > 0 ? value : undefined
}

/** An amount as people write it in the chosen language, such as ₹960,000.00. */
export function money(amount: string, currency: string, language: string): string {
  try {
    return new Intl.NumberFormat(language, { style: 'currency', currency }).format(Number(amount))
  } catch {
    return `${currency} ${amount}`
  }
}
