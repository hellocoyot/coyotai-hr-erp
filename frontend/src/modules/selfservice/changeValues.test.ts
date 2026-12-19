import { describe, expect, it } from 'vitest'
import { changedOnly, fieldProblem } from './changeValues'

describe('changedOnly', () => {
  it('keeps only the fields that differ, trimmed', () => {
    const current = { CONTACT_NUMBER: '+91 98765 43210', BLOOD_GROUP: '' }
    expect(changedOnly(current, { CONTACT_NUMBER: ' +91 90000 11111 ', BLOOD_GROUP: '' })).toEqual({ CONTACT_NUMBER: '+91 90000 11111' })
  })
  it('treats a blank as the same as nothing', () => {
    expect(changedOnly({ PERSONAL_EMAIL: '' }, { PERSONAL_EMAIL: '   ' })).toEqual({})
  })
  it('lets a person clear a field', () => {
    expect(changedOnly({ PERMANENT_ADDRESS: 'Old street' }, { PERMANENT_ADDRESS: '' })).toEqual({ PERMANENT_ADDRESS: '' })
  })
})

describe('fieldProblem', () => {
  it('needs a phone number but lets the emergency phone stay empty', () => {
    expect(fieldProblem('CONTACT_NUMBER', 'abc')).toBe('error.employee.contact-number')
    expect(fieldProblem('CONTACT_NUMBER', '+91 90000 11111')).toBeNull()
    expect(fieldProblem('EMERGENCY_CONTACT_PHONE', '')).toBeNull()
    expect(fieldProblem('EMERGENCY_CONTACT_PHONE', '12')).toBe('error.employee.emergency-phone')
  })
  it('checks email and blood group shapes', () => {
    expect(fieldProblem('PERSONAL_EMAIL', 'asha@example.test')).toBeNull()
    expect(fieldProblem('PERSONAL_EMAIL', 'asha')).toBe('error.employee.email')
    expect(fieldProblem('BLOOD_GROUP', 'O+')).toBeNull()
    expect(fieldProblem('BLOOD_GROUP', 'Z+')).toBe('error.employee.blood-group')
  })
  it('limits the length of addresses and names', () => {
    expect(fieldProblem('RESIDENTIAL_ADDRESS', 'x'.repeat(501))).toBe('error.employee.address')
    expect(fieldProblem('EMERGENCY_CONTACT_NAME', 'x'.repeat(201))).toBe('error.employee.too-long')
  })
})
