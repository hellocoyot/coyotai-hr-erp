import { LayoutDashboard, Files, Activity, ChartColumn, CircleCheckBig, Settings2, UserCog, Timer, Building2, Package, ScrollText, House, type LucideIcon, Contact, UsersRound, UserRound, FolderOpen, BookOpen, Megaphone, ClipboardList, FileCheck, CalendarDays, LogIn, Clock, CalendarCheck, Plane, AlarmClockPlus } from 'lucide-react'

/** The menu: the day's work first, then the person's own pages, which are many and would push the rest off the screen. An item shows only when the person holds its permission and its modules are on (see moduleNeeds.ts). */
export type NavItem = { to: string; label: string; icon: LucideIcon; permission?: string; platformAdminOnly?: boolean; needsCompany?: boolean; anyPermission?: string[]; badge?: 'approvals'; needsTeam?: boolean; needsEmployee?: boolean; prefix?: boolean; orTeam?: boolean; needsSetup?: boolean }

export const navGroups: { label?: string; platform?: boolean; items: NavItem[] }[] = [
  {
    items: [
      { to: '/', label: 'nav.home', icon: House },
      { to: '/approvals', prefix: true, label: 'nav.approvals', icon: CircleCheckBig, needsCompany: true, badge: 'approvals' },
    ],
  },
  {
    label: 'nav.people',
    items: [
      { to: '/people/dashboard', label: 'nav.hrDashboard', icon: LayoutDashboard, permission: 'employee.view' },
      { to: '/people/employees', prefix: true, label: 'nav.employees', icon: Contact, permission: 'employee.view' },
      { to: '/people/team', label: 'nav.myTeam', icon: UsersRound, needsCompany: true, needsTeam: true },
      { to: '/people/letters', label: 'nav.letters', icon: Files, permission: 'letters.generate' },
    ],
  },
  {
    label: 'nav.time',
    items: [
      { to: '/people/attendance', label: 'nav.attendance', icon: CalendarCheck, needsCompany: true, anyPermission: ['attendance.view'], orTeam: true },
      { to: '/people/extra-work', label: 'nav.extraWork', icon: AlarmClockPlus, needsCompany: true, anyPermission: ['attendance.view', 'attendance.assign'], orTeam: true },
      { to: '/people/punches', label: 'nav.punches', icon: Clock, needsCompany: true, anyPermission: ['attendance.view'], orTeam: true },
      { to: '/people/leave', label: 'nav.leave', icon: Plane, needsCompany: true, anyPermission: ['leave.view'], orTeam: true },
    ],
  },
  {
    label: 'nav.admin',
    items: [
      { to: '/reports', prefix: true, label: 'nav.reports', icon: ChartColumn, anyPermission: ['organization.view', 'members.view', 'audit.view', 'employee.documents_view'] },
      { to: '/setup', label: 'setup.menu', icon: Settings2, needsSetup: true, needsCompany: true, prefix: true },
    ],
  },
  {
    label: 'nav.me',
    items: [
      { to: '/me/profile', label: 'nav.myProfile', icon: UserRound, needsCompany: true, needsEmployee: true },
      { to: '/me/punch', label: 'nav.myPunch', icon: LogIn, needsCompany: true, needsEmployee: true },
      { to: '/me/attendance', label: 'nav.myAttendance', icon: CalendarCheck, needsCompany: true, needsEmployee: true },
      { to: '/me/extra-work', label: 'nav.myExtraWork', icon: AlarmClockPlus, needsCompany: true, needsEmployee: true },
      { to: '/me/leave', label: 'nav.myLeave', icon: Plane, needsCompany: true, needsEmployee: true },
      { to: '/me/time', label: 'nav.myTime', icon: CalendarDays, needsCompany: true, needsEmployee: true },
      { to: '/me/requests', prefix: true, label: 'nav.myRequests', icon: ClipboardList, needsCompany: true, needsEmployee: true },
      { to: '/me/documents', label: 'nav.myDocuments', icon: FolderOpen, needsCompany: true, needsEmployee: true },
      { to: '/me/letters', label: 'nav.myLetters', icon: FileCheck, needsCompany: true, needsEmployee: true },
      { to: '/me/policies', label: 'nav.policies', icon: BookOpen, needsCompany: true, needsEmployee: true },
      { to: '/me/announcements', label: 'nav.announcements', icon: Megaphone, needsCompany: true, needsEmployee: true },
    ],
  },
  {
    label: 'nav.platform',
    platform: true,
    items: [
      { to: '/platform/companies', label: 'nav.companies', icon: Building2 },
      { to: '/platform/plans', label: 'nav.plans', icon: Package },
      { to: '/platform/usage', label: 'nav.usage', icon: Activity },
      { to: '/platform/team', label: 'nav.team', icon: UserCog, platformAdminOnly: true },
      { to: '/platform/jobs', label: 'nav.jobs', icon: Timer },
      { to: '/platform/log', label: 'nav.log', icon: ScrollText },
    ],
  },
]
