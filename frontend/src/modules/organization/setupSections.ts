import { BookOpen, Briefcase, Building2, CalendarCheck, CalendarDays, CalendarHeart, CalendarRange, Clock, FileText, History, Layers, ListPlus, LogIn, Mail, MapPin, Megaphone, MessageSquareText, Network, PenLine, Settings2, ShieldCheck, Tags, UserCheck, Users, Workflow, type LucideIcon } from 'lucide-react'
import { meets, screenNeeds } from '../../app/moduleNeeds'

export type SetupSectionInfo = { key: string; icon: LucideIcon; permission: string }

/** The setup screens, in the groups shown on the Setup page. Titles and short notes are in the translations under `setup.tabs` and `setup.hint`. */
export const setupGroups: { key: string; sections: SetupSectionInfo[] }[] = [
  {
    key: 'company',
    sections: [
      { key: 'settings', icon: Settings2, permission: 'organization.view' },
      { key: 'legal-companies', icon: Building2, permission: 'organization.view' },
      { key: 'branches', icon: MapPin, permission: 'organization.view' },
      { key: 'departments', icon: Network, permission: 'organization.view' },
    ],
  },
  {
    key: 'employee',
    sections: [
      { key: 'job-titles', icon: Briefcase, permission: 'organization.view' },
      { key: 'grades', icon: Layers, permission: 'organization.view' },
      { key: 'categories', icon: Tags, permission: 'organization.view' },
      { key: 'employment-types', icon: UserCheck, permission: 'organization.view' },
      { key: 'document-types', icon: FileText, permission: 'documents.types_manage' },
      { key: 'custom-fields', icon: ListPlus, permission: 'customfields.manage' },
    ],
  },
  {
    key: 'time',
    sections: [
      { key: 'shifts', icon: Clock, permission: 'attendance.setup' },
      { key: 'attendance-rules', icon: CalendarCheck, permission: 'attendance.setup' },
      { key: 'punch-rules', icon: LogIn, permission: 'attendance.setup' },
    ],
  },
  {
    key: 'leave',
    sections: [
      { key: 'leave-types', icon: CalendarHeart, permission: 'leave.setup' },
      { key: 'leave-policies', icon: CalendarRange, permission: 'leave.setup' },
      { key: 'holidays', icon: CalendarDays, permission: 'attendance.setup' },
    ],
  },
  {
    key: 'communication',
    sections: [
      { key: 'letter-templates', icon: Mail, permission: 'letters.templates_manage' },
      { key: 'letter-signing', icon: PenLine, permission: 'letters.templates_manage' },
      { key: 'policies', icon: BookOpen, permission: 'policies.manage' },
      { key: 'announcements', icon: Megaphone, permission: 'announcements.manage' },
      { key: 'notification-messages', icon: MessageSquareText, permission: 'notifications.manage' },
    ],
  },
  {
    key: 'access',
    sections: [
      { key: 'people', icon: Users, permission: 'members.view' },
      { key: 'roles', icon: ShieldCheck, permission: 'roles.manage' },
      { key: 'approval-chains', icon: Workflow, permission: 'workflow.manage' },
      { key: 'audit', icon: History, permission: 'audit.view' },
    ],
  },
]

/** The setup screens this person may open: they hold the permission and the company has the module. Empty groups are left out. */
export const setupGroupsFor = (permissions: string[], modules: string[]) =>
  setupGroups
    .map((g) => ({ ...g, sections: g.sections.filter((s) => permissions.includes(s.permission) && meets(screenNeeds[`/setup/${s.key}`], modules)) }))
    .filter((g) => g.sections.length > 0)
