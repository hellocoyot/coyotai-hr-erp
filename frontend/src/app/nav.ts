import { Briefcase, Building2, House, Layers, type LucideIcon, MapPin, Network, ShieldCheck, Tags, UserCheck, Users } from 'lucide-react'

/** The menu. An item shows only when the person holds its permission. */
export type NavItem = { to: string; label: string; icon: LucideIcon; permission?: string }

export const navGroups: { label?: string; items: NavItem[] }[] = [
  { items: [{ to: '/', label: 'nav.home', icon: House }] },
  {
    label: 'nav.people',
    items: [
      { to: '/setup/people', label: 'setup.tabs.people', icon: Users, permission: 'members.view' },
      { to: '/setup/roles', label: 'setup.tabs.roles', icon: ShieldCheck, permission: 'roles.manage' },
    ],
  },
  {
    label: 'setup.title',
    items: [
      { to: '/setup/legal-companies', label: 'setup.tabs.legal-companies', icon: Building2, permission: 'organization.view' },
      { to: '/setup/branches', label: 'setup.tabs.branches', icon: MapPin, permission: 'organization.view' },
      { to: '/setup/departments', label: 'setup.tabs.departments', icon: Network, permission: 'organization.view' },
      { to: '/setup/job-titles', label: 'setup.tabs.job-titles', icon: Briefcase, permission: 'organization.view' },
      { to: '/setup/grades', label: 'setup.tabs.grades', icon: Layers, permission: 'organization.view' },
      { to: '/setup/categories', label: 'setup.tabs.categories', icon: Tags, permission: 'organization.view' },
      { to: '/setup/employment-types', label: 'setup.tabs.employment-types', icon: UserCheck, permission: 'organization.view' },
    ],
  },
]
