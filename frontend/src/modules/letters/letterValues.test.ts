import { describe, expect, it } from 'vitest'
import { blankExtras, buildExtrasSchema, cleanExtras, fieldsIn, hasStrayBraces, insertField, letterError, printable, unknownFields, wordingProblem } from './letterValues'

const ALLOWED = ['employee.name', 'job.title', 'extra.pay']

describe('fields in the wording', () => {
  it('are found once each, in order, whatever the spacing', () => {
    expect(fieldsIn('Dear {{employee.name}}, {{ job.title }} and {{employee.name}}')).toEqual(['employee.name', 'job.title'])
    expect(fieldsIn('nothing')).toEqual([])
  })
  it('that the kind does not offer are named', () => {
    expect(unknownFields('{{employee.salary}} {{employee.name}}', ALLOWED)).toEqual(['employee.salary'])
  })
  it('leave stray braces detectable', () => {
    expect(hasStrayBraces('Dear {{employee.name}}')).toBe(false)
    expect(hasStrayBraces('Dear {{employee.name')).toBe(true)
    expect(hasStrayBraces('oops }}')).toBe(true)
  })
})

describe('inserting a field', () => {
  it('goes at the cursor and the cursor lands after it', () => {
    expect(insertField('Dear ,', 5, 5, 'employee.name')).toEqual({ text: 'Dear {{employee.name}},', cursor: 22 })
  })
  it('replaces a selection', () => {
    expect(insertField('Dear XXX,', 5, 8, 'job.title')).toEqual({ text: 'Dear {{job.title}},', cursor: 18 })
  })
})

describe('printable', () => {
  it('allows English and Western European text, refuses other scripts', () => {
    expect(printable('Plain text, café, “quotes”, €5\nnew line')).toBe(true)
    expect(printable('മലയാളം')).toBe(false)
    expect(printable('مرحبا')).toBe(false)
  })
})

describe('wordingProblem', () => {
  it('finds the first thing wrong', () => {
    expect(wordingProblem('', 'x', ALLOWED)).toEqual({ key: 'error.letter.name' })
    expect(wordingProblem('NOC', '  ', ALLOWED)).toEqual({ key: 'error.letter.body' })
    expect(wordingProblem('NOC', '{{employee.salary}}', ALLOWED)).toEqual({ key: 'error.letter.field', field: 'employee.salary' })
    expect(wordingProblem('NOC', '{{employee.name', ALLOWED)).toEqual({ key: 'error.letter.braces' })
    expect(wordingProblem('NOC', 'മലയാളം', ALLOWED)).toEqual({ key: 'error.letter.script' })
    expect(wordingProblem('NOC', 'Dear {{employee.name}}', ALLOWED)).toBeNull()
  })
})

describe('the extra values of a letter', () => {
  const extras = [
    { key: 'lastWorkingDay', date: true, required: true },
    { key: 'purpose', date: false, required: false },
  ]
  it('need the required ones and a real date', () => {
    const schema = buildExtrasSchema(extras)
    expect(schema.safeParse(blankExtras(extras)).success).toBe(false)
    expect(schema.safeParse({ lastWorkingDay: '31/03/2027', purpose: '' }).success).toBe(false)
    expect(schema.safeParse({ lastWorkingDay: '2027-03-31', purpose: '' }).success).toBe(true)
    expect(schema.safeParse({ lastWorkingDay: '2027-03-31', purpose: 'മലയാളം' }).success).toBe(false)
  })
  it('are sent without the empty ones', () => {
    expect(cleanExtras({ lastWorkingDay: ' 2027-03-31 ', purpose: '' })).toEqual({ lastWorkingDay: '2027-03-31' })
  })
})

describe('letterError', () => {
  it('reads the code and the field of a server answer', () => {
    expect(letterError({ code: 'letter.extra', field: 'purpose' })).toEqual({ code: 'letter.extra', field: 'purpose' })
    expect(letterError(undefined)).toEqual({ code: 'unknown', field: undefined })
  })
})
