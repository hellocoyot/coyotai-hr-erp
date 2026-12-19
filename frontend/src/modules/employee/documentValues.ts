import { z } from 'zod'
import type { components } from '../../api/schema'

export type DocumentView = components['schemas']['EmployeeDocumentView']
export type DocumentTypeView = components['schemas']['DocumentTypeView']

/** Files accepted for a document, as on the server: PDF and pictures, up to 10 MB. */
export const ACCEPT = '.pdf,.png,.jpg,.jpeg,.webp,application/pdf,image/png,image/jpeg,image/webp'
export const MAX_BYTES = 10 * 1024 * 1024

const DATE = /^\d{4}-\d{2}-\d{2}$/

/** Whole days from one business date to another (both yyyy-mm-dd). */
export function daysBetween(from: string, to: string): number {
  const at = (value: string) => {
    const [year, month, day] = value.split('-').map(Number)
    return Date.UTC(year, month - 1, day)
  }
  return Math.round((at(to) - at(from)) / 86_400_000)
}

export type Expiry = { kind: 'none' | 'valid' | 'soon' | 'today' | 'expired'; days: number }

/** How close a document is to its expiry date: "soon" is within 30 days. A document is still valid on its last day. */
export function expiryState(expiry: string | null | undefined, today: string): Expiry {
  if (!expiry) return { kind: 'none', days: 0 }
  const days = daysBetween(today, expiry)
  if (days < 0) return { kind: 'expired', days: -days }
  if (days === 0) return { kind: 'today', days }
  return { kind: days <= 30 ? 'soon' : 'valid', days }
}

/** The reason a file cannot be sent, as a translation key, or null when it is fine. */
export function fileProblem(file: { name: string; size: number }): string | null {
  if (file.size === 0) return 'employees.docs.errors.fileEmpty'
  if (file.size > MAX_BYTES) return 'employees.docs.errors.fileSize'
  if (!/\.(pdf|png|jpe?g|webp)$/i.test(file.name)) return 'employees.docs.errors.fileType'
  return null
}

export type DocumentFormValues = {
  typeId: string
  title: string
  issueDate: string
  expiryDate: string
  remark: string
}

export const blankDocument = (typeId = ''): DocumentFormValues => ({ typeId, title: '', issueDate: '', expiryDate: '', remark: '' })

export const fromDocument = (d: DocumentView): DocumentFormValues => ({
  typeId: d.typeId,
  title: d.title ?? '',
  issueDate: d.issueDate ?? '',
  expiryDate: d.expiryDate ?? '',
  remark: d.remark ?? '',
})

/** Checks run before sending. Messages are translation keys; the server checks everything again. */
export function buildDocumentSchema(needsType: boolean) {
  const optionalDate = z.string().refine((v) => v === '' || (DATE.test(v) && v >= '1950-01-01'), 'employees.docs.errors.date')
  return z
    .object({
      typeId: needsType ? z.string().min(1, 'employees.docs.errors.type') : z.string(),
      title: z.string().max(200, 'employees.docs.errors.title'),
      issueDate: optionalDate,
      expiryDate: optionalDate,
      remark: z.string().max(500, 'employees.docs.errors.remark'),
    })
    .refine((v) => !v.issueDate || !v.expiryDate || v.expiryDate >= v.issueDate, {
      path: ['expiryDate'],
      message: 'employees.docs.errors.expiryBeforeIssue',
    })
}

/** The fields to send with the file: empty ones are left out. */
export function toFormData(values: DocumentFormValues, file: File | null, version?: number): FormData {
  const data = new FormData()
  if (file) data.append('file', file)
  if (values.typeId) data.append('typeId', values.typeId)
  if (version !== undefined) data.append('version', String(version))
  for (const key of ['title', 'issueDate', 'expiryDate', 'remark'] as const) {
    if (values[key].trim()) data.append(key, values[key].trim())
  }
  return data
}
