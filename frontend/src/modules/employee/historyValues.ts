import type { components } from '../../api/schema'

export type HistoryLine = components['schemas']['HistoryLine']

export const FILTERS = ['all', 'promotions', 'transfers', 'salary'] as const
export type Filter = (typeof FILTERS)[number]

/** Which lines each filter button shows. */
export function matches(filter: Filter, line: HistoryLine): boolean {
  switch (filter) {
    case 'promotions':
      return line.kind === 'PROMOTION'
    case 'transfers':
      return line.kind === 'TRANSFER'
    case 'salary':
      return line.kind === 'PAY_SET' || line.kind === 'PAY_REVISED'
    default:
      return true
  }
}
