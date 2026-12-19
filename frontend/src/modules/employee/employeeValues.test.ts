import { describe, expect, it } from 'vitest'
import { blankValues, buildSchema, customProblem, fromView, initials, toRequest, today, type CustomFieldView, type EmployeeView } from './employeeValues'

const NOW = new Date(2026, 11, 19)

const valid = {
  ...blankValues,
  firstName: 'Asha',
  lastName: 'Nair',
  dateOfBirth: '1990-04-12',
  gender: 'FEMALE',
  contactNumber: '+91 98765 43210',
}

const field = (over: Partial<CustomFieldView>): CustomFieldView => ({
  id: 'f1',
  version: 0,
  name: 'Shirt size',
  type: 'TEXT',
  choices: [],
  required: false,
  active: true,
  sortOrder: 0,
  ...over,
})

const messages = (values: typeof valid, fields: CustomFieldView[] = []) => {
  const result = buildSchema(fields, NOW).safeParse(values)
  return result.success ? [] : result.error.issues.map((i) => `${i.path.join('.')}:${i.message}`)
}

describe('employee form checks', () => {
  it('accepts the compulsory fields alone', () => {
    expect(messages(valid)).toEqual([])
  })

  it('asks for name, birth date, gender and contact number', () => {
    expect(messages({ ...valid, firstName: ' ' })).toEqual(['firstName:employees.errors.required'])
    expect(messages({ ...valid, lastName: '' })).toEqual(['lastName:employees.errors.required'])
    expect(messages({ ...valid, gender: '' })).toEqual(['gender:employees.errors.required'])
    expect(messages({ ...valid, dateOfBirth: '' })).toEqual(['dateOfBirth:employees.errors.birthDate'])
    expect(messages({ ...valid, contactNumber: 'call me' })).toEqual(['contactNumber:employees.errors.phone'])
  })

  it('refuses a birth date that is today, in the future or before 1900', () => {
    expect(today(NOW)).toBe('2026-12-19')
    expect(messages({ ...valid, dateOfBirth: '2026-12-19' })).toHaveLength(1)
    expect(messages({ ...valid, dateOfBirth: '2999-01-01' })).toHaveLength(1)
    expect(messages({ ...valid, dateOfBirth: '1899-12-31' })).toHaveLength(1)
    expect(messages({ ...valid, dateOfBirth: '2026-12-18' })).toEqual([])
  })

  it('checks email shapes only when something is typed', () => {
    expect(messages({ ...valid, workEmail: 'asha@alpha.test', personalEmail: '' })).toEqual([])
    expect(messages({ ...valid, workEmail: 'asha@' })).toEqual(['workEmail:employees.errors.email'])
    expect(messages({ ...valid, emergencyContactPhone: 'abc' })).toEqual(['emergencyContactPhone:employees.errors.phone'])
  })

  it('checks the company\'s own fields by kind and "required"', () => {
    const size = field({ id: 's', type: 'DROPDOWN', choices: ['S', 'M'], required: true })
    const kids = field({ id: 'k', type: 'NUMBER' })
    const day = field({ id: 'd', type: 'DATE' })
    expect(messages(valid, [size])).toEqual(['custom.s:employees.errors.required'])
    expect(messages({ ...valid, custom: { s: 'XL' } }, [size])).toEqual(['custom.s:employees.errors.choice'])
    expect(messages({ ...valid, custom: { s: 'M', k: 'two' } }, [size, kids])).toEqual(['custom.k:employees.errors.number'])
    expect(messages({ ...valid, custom: { s: 'M', k: '2.5', d: '12/04/2020' } }, [size, kids, day])).toEqual(['custom.d:employees.errors.date'])
    expect(messages({ ...valid, custom: { s: 'M', k: '2', d: '2020-04-12' } }, [size, kids, day])).toEqual([])
    expect(customProblem(field({ type: 'YES_NO' }), 'true')).toBeUndefined()
  })
})

describe('turning a form into a request and back', () => {
  it('leaves out empty optional values and trims the rest', () => {
    const request = toRequest({ ...valid, firstName: ' Asha ', middleName: '  ', workEmail: ' a@b.test ', sendInvitation: true }, [])
    expect(request.firstName).toBe('Asha')
    expect(request.middleName).toBeUndefined()
    expect(request.workEmail).toBe('a@b.test')
    expect(request.maritalStatus).toBeUndefined()
    expect(request.sendInvitation).toBe(true)
    expect(request.version).toBeUndefined()
  })

  it('sends every custom field, so an emptied one is cleared, and never sends an invitation when changing', () => {
    const fields = [field({ id: 'a' }), field({ id: 'b' })]
    const request = toRequest({ ...valid, custom: { a: ' x ' }, sendInvitation: true }, fields, 3)
    expect(request.customValues).toEqual({ a: 'x', b: '' })
    expect(request.sendInvitation).toBeUndefined()
    expect(request.version).toBe(3)
  })

  it('fills the form from a saved employee', () => {
    const saved = { ...valid, id: 'e1', version: 2, name: 'Asha Nair', employeeNumber: 'EMP-0001', middleName: undefined, customValues: { a: '1' }, hasLogin: false, own: false, canEdit: true } as unknown as EmployeeView
    const values = fromView(saved)
    expect(values.middleName).toBe('')
    expect(values.custom).toEqual({ a: '1' })
    expect(values.sendInvitation).toBe(false)
  })

  it('makes initials for the round badge', () => {
    expect(initials('Asha Nair')).toBe('AN')
    expect(initials('Asha Priya Nair')).toBe('AP')
    expect(initials('  madonna ')).toBe('M')
  })
})
