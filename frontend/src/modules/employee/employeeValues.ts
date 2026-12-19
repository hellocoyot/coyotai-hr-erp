import { z } from 'zod'
import type { components } from '../../api/schema'

export type EmployeeView = components['schemas']['EmployeeView']
export type CustomFieldView = components['schemas']['CustomFieldView']
export type EmployeeRequest = components['schemas']['EmployeeRequest']

export const GENDERS = ['MALE', 'FEMALE', 'OTHER', 'PREFER_NOT_TO_SAY'] as const
export const MARITAL_STATUSES = ['SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED', 'PREFER_NOT_TO_SAY'] as const
export const BLOOD_GROUPS = ['A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-'] as const

const PHONE = /^[0-9+()\- ]{6,20}$/
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/
const DATE = /^\d{4}-\d{2}-\d{2}$/

/** Today as a business date (yyyy-mm-dd) in the browser's own time. */
export function today(now = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}

export type FormValues = {
  firstName: string
  middleName: string
  lastName: string
  dateOfBirth: string
  gender: string
  maritalStatus: string
  bloodGroup: string
  nationality: string
  contactNumber: string
  personalEmail: string
  workEmail: string
  residentialAddress: string
  permanentAddress: string
  emergencyContactName: string
  emergencyContactRelationship: string
  emergencyContactPhone: string
  /** Values of the company's own fields, by field id. */
  custom: Record<string, string>
  sendInvitation: boolean
}

export const blankValues: FormValues = {
  firstName: '',
  middleName: '',
  lastName: '',
  dateOfBirth: '',
  gender: '',
  maritalStatus: '',
  bloodGroup: '',
  nationality: '',
  contactNumber: '',
  personalEmail: '',
  workEmail: '',
  residentialAddress: '',
  permanentAddress: '',
  emergencyContactName: '',
  emergencyContactRelationship: '',
  emergencyContactPhone: '',
  custom: {},
  sendInvitation: false,
}

/**
 * The checks run before anything is sent. The messages are translation keys. The server checks everything again,
 * so these only save a round trip.
 */
export function buildSchema(fields: CustomFieldView[], now = new Date()) {
  const optionalEmail = z.string().trim().max(254).refine((v) => v === '' || EMAIL.test(v), 'employees.errors.email')
  const optionalPhone = z.string().trim().refine((v) => v === '' || PHONE.test(v), 'employees.errors.phone')
  return z
    .object({
      firstName: z.string().trim().min(1, 'employees.errors.required').max(100),
      middleName: z.string().trim().max(100),
      lastName: z.string().trim().min(1, 'employees.errors.required').max(100),
      dateOfBirth: z
        .string()
        .refine((v) => DATE.test(v) && v >= '1900-01-01' && v < today(now), 'employees.errors.birthDate'),
      gender: z.string().refine((v) => (GENDERS as readonly string[]).includes(v), 'employees.errors.required'),
      maritalStatus: z.string(),
      bloodGroup: z.string(),
      nationality: z.string().trim().max(60),
      contactNumber: z.string().trim().regex(PHONE, 'employees.errors.phone'),
      personalEmail: optionalEmail,
      workEmail: optionalEmail,
      residentialAddress: z.string().trim().max(500),
      permanentAddress: z.string().trim().max(500),
      emergencyContactName: z.string().trim().max(200),
      emergencyContactRelationship: z.string().trim().max(60),
      emergencyContactPhone: optionalPhone,
      custom: z.record(z.string(), z.string()),
      sendInvitation: z.boolean(),
    })
    .superRefine((values, context) => {
      for (const field of fields) {
        const value = (values.custom[field.id] ?? '').trim()
        const problem = customProblem(field, value)
        if (problem) context.addIssue({ code: 'custom', path: ['custom', field.id], message: problem })
      }
    })
}

/** What is wrong with one custom field's value, as a translation key, or nothing. */
export function customProblem(field: CustomFieldView, value: string): string | undefined {
  if (value === '') return field.required ? 'employees.errors.required' : undefined
  if (field.type === 'NUMBER' && Number.isNaN(Number(value))) return 'employees.errors.number'
  if (field.type === 'DATE' && !DATE.test(value)) return 'employees.errors.date'
  if (field.type === 'DROPDOWN' && !field.choices.includes(value)) return 'employees.errors.choice'
  return undefined
}

const orUndefined = (value: string) => (value.trim() === '' ? undefined : value.trim())

/** Form values to what the server expects. Empty optional values are left out. */
export function toRequest(values: FormValues, fields: CustomFieldView[], version?: number): EmployeeRequest {
  const custom: Record<string, string> = {}
  for (const field of fields) custom[field.id] = (values.custom[field.id] ?? '').trim()
  return {
    firstName: values.firstName.trim(),
    middleName: orUndefined(values.middleName),
    lastName: values.lastName.trim(),
    dateOfBirth: values.dateOfBirth,
    gender: values.gender as EmployeeRequest['gender'],
    maritalStatus: (orUndefined(values.maritalStatus) ?? undefined) as EmployeeRequest['maritalStatus'],
    bloodGroup: orUndefined(values.bloodGroup),
    nationality: orUndefined(values.nationality),
    contactNumber: values.contactNumber.trim(),
    personalEmail: orUndefined(values.personalEmail),
    workEmail: orUndefined(values.workEmail),
    residentialAddress: orUndefined(values.residentialAddress),
    permanentAddress: orUndefined(values.permanentAddress),
    emergencyContactName: orUndefined(values.emergencyContactName),
    emergencyContactRelationship: orUndefined(values.emergencyContactRelationship),
    emergencyContactPhone: orUndefined(values.emergencyContactPhone),
    customValues: custom,
    sendInvitation: version === undefined ? values.sendInvitation : undefined,
    version,
  }
}

/** A saved employee back into form values. */
export function fromView(employee: EmployeeView): FormValues {
  return {
    firstName: employee.firstName,
    middleName: employee.middleName ?? '',
    lastName: employee.lastName,
    dateOfBirth: employee.dateOfBirth,
    gender: employee.gender,
    maritalStatus: employee.maritalStatus ?? '',
    bloodGroup: employee.bloodGroup ?? '',
    nationality: employee.nationality ?? '',
    contactNumber: employee.contactNumber,
    personalEmail: employee.personalEmail ?? '',
    workEmail: employee.workEmail ?? '',
    residentialAddress: employee.residentialAddress ?? '',
    permanentAddress: employee.permanentAddress ?? '',
    emergencyContactName: employee.emergencyContactName ?? '',
    emergencyContactRelationship: employee.emergencyContactRelationship ?? '',
    emergencyContactPhone: employee.emergencyContactPhone ?? '',
    custom: { ...employee.customValues },
    sendInvitation: false,
  }
}

/** Up to two capital letters for a round badge. */
export function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join('')
}
