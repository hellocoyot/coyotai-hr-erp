import { useParams } from 'react-router'
import { People } from '../access/People'
import { Roles } from '../access/Roles'
import { useCompanies } from '../tenancy/useCompanies'
import { AuditPage } from '../audit/AuditPage'
import { CustomFields } from '../employee/CustomFields'
import { DocumentTypes } from '../employee/DocumentTypes'
import { AnnouncementSetup } from '../selfservice/AnnouncementSetup'
import { PolicySetup } from '../selfservice/PolicySetup'
import { LetterSigning } from '../letters/LetterSigning'
import { LetterTemplates } from '../letters/LetterTemplates'
import { ChainsPage } from '../workflow/ChainsPage'
import { WordingPage } from '../notification/WordingPage'
import { SettingsPage } from '../company/SettingsPage'
import { Branches, Departments, LegalEntities, SimpleList } from './sections'

// Each section with the permission needed to see it.
const sections = {
  'approval-chains': { permission: 'workflow.manage', element: <ChainsPage /> },
  'notification-messages': { permission: 'notifications.manage', element: <WordingPage /> },
  'custom-fields': { permission: 'customfields.manage', element: <CustomFields /> },
  'document-types': { permission: 'documents.types_manage', element: <DocumentTypes /> },
  policies: { permission: 'policies.manage', element: <PolicySetup /> },
  announcements: { permission: 'announcements.manage', element: <AnnouncementSetup /> },
  'letter-templates': { permission: 'letters.templates_manage', element: <LetterTemplates /> },
  'letter-signing': { permission: 'letters.templates_manage', element: <LetterSigning /> },
  audit: { permission: 'audit.view', element: <AuditPage /> },
  settings: { permission: 'organization.view', element: <SettingsPage /> },
  'legal-companies': { permission: 'organization.view', element: <LegalEntities /> },
  branches: { permission: 'organization.view', element: <Branches /> },
  departments: { permission: 'organization.view', element: <Departments /> },
  'job-titles': { permission: 'organization.view', element: <SimpleList kind="designations" /> },
  grades: { permission: 'organization.view', element: <SimpleList kind="grades" /> },
  categories: { permission: 'organization.view', element: <SimpleList kind="employee_categories" /> },
  'employment-types': { permission: 'organization.view', element: <SimpleList kind="employment_types" /> },
  people: { permission: 'members.view', element: <People /> },
  roles: { permission: 'roles.manage', element: <Roles /> },
} as const
type Section = keyof typeof sections

/** One setup screen. The menu is in the app's frame. */
export function SetupPage() {
  const { section = '' } = useParams()
  const permissions = useCompanies().data?.permissions ?? []
  const allowed = (Object.keys(sections) as Section[]).filter((key) => permissions.includes(sections[key].permission))
  const current = allowed.find((key) => key === section) ?? allowed[0]
  if (!current) return null
  // A new key drops any half-filled form when the section changes.
  return <div key={current} className="flex flex-col gap-5">{sections[current].element}</div>
}
