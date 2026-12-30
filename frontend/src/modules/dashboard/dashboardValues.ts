import type { components } from '../../api/schema'
import type { DateFormat } from '../company/format'

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

export type DashboardPerson = components['schemas']['DashboardPerson']
export type DashboardList = components['schemas']['DashboardList']
export type DashboardBar = components['schemas']['DashboardBar']
export type HrDashboard = components['schemas']['HrDashboard']
export type AttendanceMonth = components['schemas']['AttendanceDashboardMonth']

export type ListWidget = 'newJoinings' | 'onProbation' | 'birthdays' | 'anniversaries' | 'renewals' | 'onNotice'

/** The lists on the dashboard: first the people HR must do something about, then the new people and the happy days. */
export const LIST_GROUPS: { key: 'followUp' | 'moments'; widgets: ListWidget[] }[] = [
  { key: 'followUp', widgets: ['onProbation', 'renewals', 'onNotice'] },
  { key: 'moments', widgets: ['newJoinings', 'birthdays', 'anniversaries'] },
]

/** How many names a card shows before "Show all". */
export const PREVIEW = 5

/** A day and month only, in the way the company writes dates, so a birthday never shows a year or an age. */
export function dayAndMonth(date: string, format: DateFormat): string {
  const [, month = '', day = ''] = date.split('-')
  switch (format) {
    case 'DAY_MONTH_YEAR':
      return `${day}/${month}`
    case 'MONTH_DAY_YEAR':
      return `${month}/${day}`
    case 'YEAR_MONTH_DAY':
      return `${month}-${day}`
    case 'DAY_MONTH_NAME_YEAR':
      return `${day} ${MONTHS[Number(month) - 1]}`
  }
}

/** The width of a bar as a whole percentage of the longest bar (at least 2 so a small group is still visible). */
export function barPercent(count: number, most: number): number {
  return most <= 0 ? 0 : Math.max(2, Math.round((count / most) * 100))
}

/** The query string for the chosen legal company and branch; nothing when none is chosen. */
export function filterQuery(legalEntityId: string, branchId: string): { legalEntityId?: string; branchId?: string } {
  const out: { legalEntityId?: string; branchId?: string } = {}
  if (legalEntityId) out.legalEntityId = legalEntityId
  if (branchId) out.branchId = branchId
  return out
}
