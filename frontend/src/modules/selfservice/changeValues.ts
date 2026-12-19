import type { components } from '../../api/schema'

export type ChangeField = components['schemas']['SelfChangeField']['field']

/** The fields an employee may ask to change, in the order they are shown. */
export const CHANGE_FIELDS: ChangeField[] = [
  'CONTACT_NUMBER',
  'PERSONAL_EMAIL',
  'RESIDENTIAL_ADDRESS',
  'PERMANENT_ADDRESS',
  'EMERGENCY_CONTACT_NAME',
  'EMERGENCY_CONTACT_RELATIONSHIP',
  'EMERGENCY_CONTACT_PHONE',
  'MARITAL_STATUS',
  'BLOOD_GROUP',
]

const PHONE = /^[0-9+()\- ]{6,20}$/
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/
const BLOOD_GROUPS = ['A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-']

/** Only the fields whose text really differs from what the record holds now (blank means "empty"). */
export function changedOnly(current: Record<string, string>, edited: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {}
  for (const [field, value] of Object.entries(edited)) {
    const wanted = value.trim()
    if (wanted !== (current[field] ?? '').trim()) out[field] = wanted
  }
  return out
}

/** Why a value cannot be sent, as a translation key, or null when it is fine. The server checks everything again. */
export function fieldProblem(field: ChangeField, value: string): string | null {
  const v = value.trim()
  if (field === 'CONTACT_NUMBER') return PHONE.test(v) ? null : 'error.employee.contact-number'
  if (field === 'EMERGENCY_CONTACT_PHONE') return v === '' || PHONE.test(v) ? null : 'error.employee.emergency-phone'
  if (field === 'PERSONAL_EMAIL') return v === '' || (v.length <= 254 && EMAIL.test(v)) ? null : 'error.employee.email'
  if (field === 'BLOOD_GROUP') return v === '' || BLOOD_GROUPS.includes(v) ? null : 'error.employee.blood-group'
  if (field === 'RESIDENTIAL_ADDRESS' || field === 'PERMANENT_ADDRESS') return v.length <= 500 ? null : 'error.employee.address'
  return v.length <= 200 ? null : 'error.employee.too-long'
}
