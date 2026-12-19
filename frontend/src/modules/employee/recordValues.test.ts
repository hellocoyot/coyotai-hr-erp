import { describe, expect, it } from 'vitest'
import { blankRecord, buildRecordSchema, latestDate, toRecordRequest } from './recordValues'

const TODAY = '2026-12-19'

describe('record entries', () => {
  it('allows a day up to seven days ahead and no further', () => {
    expect(latestDate(TODAY)).toBe('2026-12-26')
    const schema = buildRecordSchema(TODAY)
    expect(schema.safeParse({ ...blankRecord(TODAY), title: 'Warning', date: '2026-12-26' }).success).toBe(true)
    expect(schema.safeParse({ ...blankRecord(TODAY), title: 'Warning', date: '2026-12-27' }).success).toBe(false)
    expect(schema.safeParse({ ...blankRecord(TODAY), title: 'Warning', date: '1949-12-31' }).success).toBe(false)
  })
  it('needs a title', () => {
    expect(buildRecordSchema(TODAY).safeParse({ ...blankRecord(TODAY), title: '  ' }).success).toBe(false)
  })
  it('sends a review period and rating only for performance entries', () => {
    const values = { ...blankRecord(TODAY), title: ' Review ', reviewPeriod: 'Apr 2025 - Mar 2026', rating: 'MEETS' }
    expect(toRecordRequest('PERFORMANCE', values)).toMatchObject({ title: 'Review', reviewPeriod: 'Apr 2025 - Mar 2026', rating: 'MEETS' })
    const warning = toRecordRequest('DISCIPLINARY', values)
    expect(warning.reviewPeriod).toBeUndefined()
    expect(warning.rating).toBeUndefined()
  })
})
