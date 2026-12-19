import { describe, expect, it } from 'vitest'
import { blankJob, buildJobSchema, confirmationFrom, fromJob, parseAmount, toJobRequest, type JobDetails } from './jobValues'

const TODAY = '2026-12-19'

const valid = {
  ...blankJob(TODAY),
  designationId: 'd',
  departmentId: 'p',
  locationId: 'l',
  employmentTypeId: 't',
}

const problems = (values: typeof valid) => {
  const result = buildJobSchema(TODAY).safeParse(values)
  return result.success ? [] : result.error.issues.map((i) => `${i.path.join('.')}:${i.message}`)
}

describe('confirmationFrom', () => {
  it('adds whole months to the joining date', () => {
    expect(confirmationFrom('2026-01-15', 6)).toBe('2026-07-15')
    expect(confirmationFrom('2026-11-20', 3)).toBe('2027-02-20')
  })
  it('falls back to the last day of a shorter month', () => {
    expect(confirmationFrom('2026-08-31', 6)).toBe('2027-02-28')
    expect(confirmationFrom('2027-08-31', 6)).toBe('2028-02-29')
  })
  it('gives nothing for bad input', () => {
    expect(confirmationFrom('', 6)).toBe('')
    expect(confirmationFrom('2026-01-15', -1)).toBe('')
  })
})

describe('job form checks', () => {
  it('accepts a complete job', () => {
    expect(problems(valid)).toEqual([])
  })
  it('asks for the required entries', () => {
    const found = problems({ ...valid, designationId: '', departmentId: '', locationId: '', employmentTypeId: '' })
    expect(found).toEqual(expect.arrayContaining(['designationId:employees.errors.required', 'departmentId:employees.errors.required',
      'locationId:employees.errors.required', 'employmentTypeId:employees.errors.required']))
  })
  it('does not let a change start before the person joined', () => {
    expect(problems({ ...valid, dateOfJoining: '2026-12-19', effectiveFrom: '2026-12-01' })).toContain(
      'effectiveFrom:employees.job.errors.effectiveBeforeJoining')
  })
  it('keeps dates in range', () => {
    expect(problems({ ...valid, dateOfJoining: '1900-01-01', effectiveFrom: '1900-01-01' })).toContain(
      'dateOfJoining:employees.job.errors.dateRange')
    expect(problems({ ...valid, effectiveFrom: '2032-01-01' })).toContain('effectiveFrom:employees.job.errors.dateRange')
  })
  it('limits probation to 60 months and notice to 365 days', () => {
    expect(problems({ ...valid, probationMonths: '61' })).toContain('probationMonths:employees.job.errors.number')
    expect(problems({ ...valid, probationMonths: '6', noticePeriodDays: '30' })).toEqual([])
    expect(problems({ ...valid, noticePeriodDays: '400' })).toContain('noticePeriodDays:employees.job.errors.number')
    expect(problems({ ...valid, noticePeriodDays: '-3' })).toContain('noticePeriodDays:employees.job.errors.number')
  })
  it('keeps the contract end and confirmation after joining', () => {
    expect(problems({ ...valid, contractEndDate: '2026-01-01' })).toContain('contractEndDate:employees.job.errors.beforeJoining')
    expect(problems({ ...valid, confirmationDate: '2026-01-01' })).toContain('confirmationDate:employees.job.errors.beforeJoining')
  })
})

describe('toJobRequest', () => {
  it('leaves empty optional entries out and turns numbers into numbers', () => {
    const request = toJobRequest({ ...valid, probationMonths: '6', noticePeriodDays: '', reportingManagerId: '' })
    expect(request.probationMonths).toBe(6)
    expect(request.noticePeriodDays).toBeUndefined()
    expect(request.reportingManagerId).toBeUndefined()
    expect(request.categoryId).toBeUndefined()
  })
})

describe('fromJob', () => {
  const ref = (id: string) => ({ id, name: id })
  const details: JobDetails = {
    dateOfJoining: '2026-01-10',
    canEdit: true,
    current: {
      validFrom: '2026-01-10',
      designation: ref('d'), department: ref('p'), branch: ref('l'), legalEntity: ref('e'), employmentType: ref('t'),
      employmentStatus: 'ON_NOTICE', probationMonths: 3, noticePeriodDays: 30, reportingManager: ref('m'),
    },
  }
  it('starts a change today from the current job', () => {
    const values = fromJob(details, TODAY)
    expect(values).toMatchObject({ effectiveFrom: TODAY, dateOfJoining: '2026-01-10', departmentId: 'p', employmentStatus: 'ON_NOTICE',
      probationMonths: '3', noticePeriodDays: '30', reportingManagerId: 'm' })
  })
  it('starts the first job on the joining date when there is one', () => {
    expect(fromJob({ dateOfJoining: '2026-12-25', canEdit: true }, TODAY).effectiveFrom).toBe('2026-12-25')
    expect(fromJob(undefined, TODAY).effectiveFrom).toBe(TODAY)
  })
})

describe('parseAmount', () => {
  it('reads plain and comma-grouped amounts', () => {
    expect(parseAmount('1200000')).toBe(1200000)
    expect(parseAmount('12,00,000.50')).toBe(1200000.5)
  })
  it('refuses zero, negatives and text', () => {
    for (const bad of ['0', '-5', 'abc', '', '1.23456']) expect(parseAmount(bad)).toBeUndefined()
  })
})
