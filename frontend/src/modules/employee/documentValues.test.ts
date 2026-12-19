import { describe, expect, it } from 'vitest'
import { blankDocument, buildDocumentSchema, daysBetween, expiryState, fileProblem, toFormData } from './documentValues'

describe('daysBetween', () => {
  it('counts whole days, across months and years', () => {
    expect(daysBetween('2026-12-19', '2026-12-19')).toBe(0)
    expect(daysBetween('2026-12-19', '2027-01-18')).toBe(30)
    expect(daysBetween('2026-12-19', '2026-12-12')).toBe(-7)
    expect(daysBetween('2027-02-27', '2027-03-01')).toBe(2)
  })
})

describe('expiryState', () => {
  const today = '2026-12-19'
  it('has no state for a document that does not expire', () => {
    expect(expiryState(undefined, today).kind).toBe('none')
    expect(expiryState(null, today).kind).toBe('none')
  })
  it('is valid far from the date, soon within 30 days, today on the day, expired after it', () => {
    expect(expiryState('2027-03-01', today)).toEqual({ kind: 'valid', days: 72 })
    expect(expiryState('2027-01-19', today)).toEqual({ kind: 'valid', days: 31 })
    expect(expiryState('2027-01-18', today)).toEqual({ kind: 'soon', days: 30 })
    expect(expiryState('2026-12-20', today)).toEqual({ kind: 'soon', days: 1 })
    expect(expiryState('2026-12-19', today)).toEqual({ kind: 'today', days: 0 })
    expect(expiryState('2026-12-18', today)).toEqual({ kind: 'expired', days: 1 })
  })
})

describe('fileProblem', () => {
  it('accepts a PDF or a picture up to 10 MB', () => {
    expect(fileProblem({ name: 'rent.PDF', size: 1000 })).toBeNull()
    expect(fileProblem({ name: 'scan.jpeg', size: 10 * 1024 * 1024 })).toBeNull()
  })
  it('refuses empty, too large and other kinds of file', () => {
    expect(fileProblem({ name: 'a.pdf', size: 0 })).toBe('employees.docs.errors.fileEmpty')
    expect(fileProblem({ name: 'a.pdf', size: 10 * 1024 * 1024 + 1 })).toBe('employees.docs.errors.fileSize')
    expect(fileProblem({ name: 'letter.docx', size: 10 })).toBe('employees.docs.errors.fileType')
  })
})

describe('the document form', () => {
  it('needs a kind only when adding, and checks the dates', () => {
    const add = buildDocumentSchema(true)
    expect(add.safeParse(blankDocument()).success).toBe(false)
    expect(add.safeParse(blankDocument('abc')).success).toBe(true)
    expect(buildDocumentSchema(false).safeParse(blankDocument()).success).toBe(true)
    const withDates = (issueDate: string, expiryDate: string) => ({ ...blankDocument('abc'), issueDate, expiryDate })
    expect(add.safeParse(withDates('2026-12-19', '2026-12-18')).success).toBe(false)
    expect(add.safeParse(withDates('2026-12-19', '2026-12-19')).success).toBe(true)
    expect(add.safeParse(withDates('19/12/2026', '')).success).toBe(false)
  })
  it('sends only what was filled in', () => {
    const file = new File(['x'], 'a.pdf', { type: 'application/pdf' })
    const data = toFormData({ ...blankDocument('abc'), title: ' Rent ', expiryDate: '2027-01-01' }, file, 3)
    for (const key of ['expiryDate', 'file', 'title', 'typeId', 'version']) expect(data.has(key)).toBe(true)
    expect(data.has('issueDate')).toBe(false)
    expect(data.has('remark')).toBe(false)
    expect(data.get('title')).toBe('Rent')
    expect(toFormData(blankDocument(), null).get('file')).toBeNull()
  })
})
