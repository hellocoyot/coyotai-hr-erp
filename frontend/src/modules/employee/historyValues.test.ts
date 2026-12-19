import { describe, expect, it } from 'vitest'
import { type HistoryLine, matches } from './historyValues'

const line = (kind: HistoryLine['kind']): HistoryLine => ({ kind, date: '2026-01-01', upcoming: false })

describe('history filters', () => {
  it('All shows every line', () => {
    expect(matches('all', line('STATUS'))).toBe(true)
    expect(matches('all', line('CREATED'))).toBe(true)
  })
  it('Promotions and Transfers show only their own kind', () => {
    expect(matches('promotions', line('PROMOTION'))).toBe(true)
    expect(matches('promotions', line('TRANSFER'))).toBe(false)
    expect(matches('transfers', line('TRANSFER'))).toBe(true)
    expect(matches('transfers', line('MANAGER'))).toBe(false)
  })
  it('Salary revisions show the first pay and every later revision', () => {
    expect(matches('salary', line('PAY_SET'))).toBe(true)
    expect(matches('salary', line('PAY_REVISED'))).toBe(true)
    expect(matches('salary', line('JOINED'))).toBe(false)
  })
})
