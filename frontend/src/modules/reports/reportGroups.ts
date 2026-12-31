import { AlarmClock, Briefcase, Building2, CalendarCheck, CalendarDays, CalendarHeart, CalendarRange, ChartColumn, FileClock, History, IdCard, Layers, LogIn, type LucideIcon, Mail, MapPin, MapPinHouse, MapPinned, Network, ScrollText, Table2, Timer, UserPlus, Users, UsersRound } from 'lucide-react'

type Group = { key: string; reports: Record<string, LucideIcon> }

/** The reports by subject, in the order they are shown, each with its picture. A report that is not named here goes to the last group. */
export const REPORT_GROUPS: Group[] = [
  { key: 'people', reports: { employees: IdCard, 'new-joinings': UserPlus, 'department-wise': UsersRound, 'branch-wise': MapPinned } },
  { key: 'attendance', reports: { 'attendance-days': CalendarCheck, 'attendance-totals': CalendarRange, 'attendance-register': Table2, 'attendance-branches': MapPinHouse, 'attendance-late': AlarmClock, overtime: Timer, punches: LogIn } },
  { key: 'leave', reports: { 'leave-requests': CalendarHeart, 'leave-departments': CalendarDays, 'leave-history': ScrollText } },
  { key: 'files', reports: { 'pending-documents': FileClock, letters: Mail } },
  { key: 'access', reports: { people: Users, 'audit-log': History } },
  { key: 'company', reports: { 'legal-companies': Building2, branches: MapPin, departments: Network, 'job-titles': Briefcase, grades: Layers } },
]

const icons = new Map(REPORT_GROUPS.flatMap((g) => Object.entries(g.reports)))
export const reportIcon = (code: string): LucideIcon => icons.get(code) ?? ChartColumn

/** The groups that have something for this person, with their reports; nothing is ever left out. */
export function groupReports<T extends { code: string }>(reports: T[]): { key: string; reports: T[] }[] {
  const last = REPORT_GROUPS.length - 1
  return REPORT_GROUPS.map((group, index) => ({
    key: group.key,
    reports: [
      ...Object.keys(group.reports).flatMap((code) => reports.filter((r) => r.code === code)),
      ...(index === last ? reports.filter((r) => !icons.has(r.code)) : []),
    ],
  })).filter((group) => group.reports.length > 0)
}
