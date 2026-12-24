import { CalendarCheck, Files, type LucideIcon, ShieldCheck, SlidersHorizontal, UsersRound } from 'lucide-react'

type Group = { key: string; icon: LucideIcon; codes: string[] }

/** The reports by subject, in the order they are shown. A report that is not named here goes to the last group. */
export const REPORT_GROUPS: Group[] = [
  { key: 'people', icon: UsersRound, codes: ['employees', 'new-joinings', 'department-wise', 'branch-wise'] },
  { key: 'attendance', icon: CalendarCheck, codes: ['attendance-days', 'punches'] },
  { key: 'files', icon: Files, codes: ['pending-documents', 'letters'] },
  { key: 'access', icon: ShieldCheck, codes: ['people', 'audit-log'] },
  { key: 'company', icon: SlidersHorizontal, codes: ['legal-companies', 'branches', 'departments', 'job-titles', 'grades'] },
]

/** The groups that have something for this person, with their reports; nothing is ever left out. */
export function groupReports<T extends { code: string }>(reports: T[]): { key: string; icon: LucideIcon; reports: T[] }[] {
  const named = new Set(REPORT_GROUPS.flatMap((g) => g.codes))
  const last = REPORT_GROUPS.length - 1
  return REPORT_GROUPS.map((group, index) => ({
    key: group.key,
    icon: group.icon,
    reports: [
      ...group.codes.flatMap((code) => reports.filter((r) => r.code === code)),
      ...(index === last ? reports.filter((r) => !named.has(r.code)) : []),
    ],
  })).filter((group) => group.reports.length > 0)
}
