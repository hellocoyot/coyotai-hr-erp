import { LayoutDashboard, FileText, Mail, PenLine, Files, Activity, ChartColumn, CircleCheckBig, Workflow, History, MessageSquareText, Settings2, UserCog, Timer, Briefcase, Building2, Package, ScrollText, House, Layers, type LucideIcon, MapPin, Network, ShieldCheck, Tags, UserCheck, Users, Contact, ListPlus, UsersRound, UserRound, FolderOpen, BookOpen, Megaphone, ClipboardList, FileCheck } from 'lucide-react'

/** The menu. An item shows only when the person holds its permission. */
export type NavItem = { to: string; label: string; icon: LucideIcon; permission?: string; platformAdminOnly?: boolean; needsCompany?: boolean; anyPermission?: string[]; badge?: 'approvals'; needsTeam?: boolean; needsEmployee?: boolean }

export const navGroups: { label?: string; platform?: boolean; items: NavItem[] }[] = [
  {
    items: [
      { to: '/', label: 'nav.home', icon: House },
      { to: '/approvals', label: 'nav.approvals', icon: CircleCheckBig, needsCompany: true, badge: 'approvals' },
      { to: '/reports', label: 'nav.reports', icon: ChartColumn, anyPermission: ['organization.view', 'members.view', 'audit.view', 'employee.documents_view'] },
    ],
  },
  {
    label: 'nav.me',
    items: [
      { to: '/me/profile', label: 'nav.myProfile', icon: UserRound, needsCompany: true, needsEmployee: true },
      { to: '/me/documents', label: 'nav.myDocuments', icon: FolderOpen, needsCompany: true, needsEmployee: true },
      { to: '/me/letters', label: 'nav.myLetters', icon: FileCheck, needsCompany: true, needsEmployee: true },
      { to: '/me/policies', label: 'nav.policies', icon: BookOpen, needsCompany: true, needsEmployee: true },
      { to: '/me/announcements', label: 'nav.announcements', icon: Megaphone, needsCompany: true, needsEmployee: true },
      { to: '/me/requests', label: 'nav.myRequests', icon: ClipboardList, needsCompany: true, needsEmployee: true },
    ],
  },
  {
    label: 'nav.people',
    items: [
      { to: '/people/dashboard', label: 'nav.hrDashboard', icon: LayoutDashboard, permission: 'employee.view' },
      { to: '/people/employees', label: 'nav.employees', icon: Contact, permission: 'employee.view' },
      { to: '/people/letters', label: 'nav.letters', icon: Files, permission: 'letters.generate' },
      { to: '/people/team', label: 'nav.myTeam', icon: UsersRound, needsCompany: true, needsTeam: true },
    ],
  },
  {
    label: 'setup.title',
    items: [
      { to: '/setup/settings', label: 'setup.tabs.settings', icon: Settings2, permission: 'organization.view' },
      { to: '/setup/people', label: 'setup.tabs.people', icon: Users, permission: 'members.view' },
      { to: '/setup/roles', label: 'setup.tabs.roles', icon: ShieldCheck, permission: 'roles.manage' },
      { to: '/setup/audit', label: 'setup.tabs.audit', icon: History, permission: 'audit.view' },
      { to: '/setup/custom-fields', label: 'setup.tabs.custom-fields', icon: ListPlus, permission: 'customfields.manage' },
      { to: '/setup/document-types', label: 'setup.tabs.document-types', icon: FileText, permission: 'documents.types_manage' },
      { to: '/setup/policies', label: 'setup.tabs.policies', icon: BookOpen, permission: 'policies.manage' },
      { to: '/setup/announcements', label: 'setup.tabs.announcements', icon: Megaphone, permission: 'announcements.manage' },
      { to: '/setup/letter-templates', label: 'setup.tabs.letter-templates', icon: Mail, permission: 'letters.templates_manage' },
      { to: '/setup/letter-signing', label: 'setup.tabs.letter-signing', icon: PenLine, permission: 'letters.templates_manage' },
      { to: '/setup/approval-chains', label: 'setup.tabs.approval-chains', icon: Workflow, permission: 'workflow.manage' },
      { to: '/setup/notification-messages', label: 'setup.tabs.notification-messages', icon: MessageSquareText, permission: 'notifications.manage' },
      { to: '/setup/legal-companies', label: 'setup.tabs.legal-companies', icon: Building2, permission: 'organization.view' },
      { to: '/setup/branches', label: 'setup.tabs.branches', icon: MapPin, permission: 'organization.view' },
      { to: '/setup/departments', label: 'setup.tabs.departments', icon: Network, permission: 'organization.view' },
      { to: '/setup/job-titles', label: 'setup.tabs.job-titles', icon: Briefcase, permission: 'organization.view' },
      { to: '/setup/grades', label: 'setup.tabs.grades', icon: Layers, permission: 'organization.view' },
      { to: '/setup/categories', label: 'setup.tabs.categories', icon: Tags, permission: 'organization.view' },
      { to: '/setup/employment-types', label: 'setup.tabs.employment-types', icon: UserCheck, permission: 'organization.view' },
    ],
  },
  {
    label: 'nav.platform',
    platform: true,
    items: [
      { to: '/platform/companies', label: 'nav.companies', icon: Building2 },
      { to: '/platform/plans', label: 'nav.plans', icon: Package },
      { to: '/platform/usage', label: 'nav.usage', icon: Activity },
      { to: '/platform/log', label: 'nav.log', icon: ScrollText },
      { to: '/platform/jobs', label: 'nav.jobs', icon: Timer },
      { to: '/platform/team', label: 'nav.team', icon: UserCog, platformAdminOnly: true },
    ],
  },
]
