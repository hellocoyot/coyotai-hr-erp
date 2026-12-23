import { BookOpen, Briefcase, Building2, CalendarCheck, CalendarDays, Clock, FileText, History, Layers, ListPlus, LogIn, Mail, MapPin, Megaphone, MessageSquareText, Network, PenLine, Settings2, ShieldCheck, Tags, UserCheck, Users, Workflow, type LucideIcon } from 'lucide-react'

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
      { key: 'custom-fields', icon: ListPlus, permission: 'customfields.manage' },
    ],
  },
  {
    key: 'time',
    sections: [
      { key: 'shifts', icon: Clock, permission: 'attendance.setup' },
      { key: 'holidays', icon: CalendarDays, permission: 'attendance.setup' },
      { key: 'punch-rules', icon: LogIn, permission: 'attendance.setup' },
      { key: 'attendance-rules', icon: CalendarCheck, permission: 'attendance.setup' },
    ],
  },
  {
    key: 'access',
    sections: [
      { key: 'people', icon: Users, permission: 'members.view' },
      { key: 'roles', icon: ShieldCheck, permission: 'roles.manage' },
      { key: 'audit', icon: History, permission: 'audit.view' },
    ],
  },
  {
    key: 'documents',
    sections: [
      { key: 'document-types', icon: FileText, permission: 'documents.types_manage' },
      { key: 'policies', icon: BookOpen, permission: 'policies.manage' },
      { key: 'announcements', icon: Megaphone, permission: 'announcements.manage' },
      { key: 'letter-templates', icon: Mail, permission: 'letters.templates_manage' },
      { key: 'letter-signing', icon: PenLine, permission: 'letters.templates_manage' },
    ],
  },
  {
    key: 'approvals',
    sections: [
      { key: 'approval-chains', icon: Workflow, permission: 'workflow.manage' },
      { key: 'notification-messages', icon: MessageSquareText, permission: 'notifications.manage' },
    ],
  },
]

export const allSetupPermissions = [...new Set(setupGroups.flatMap((g) => g.sections.map((s) => s.permission)))]
