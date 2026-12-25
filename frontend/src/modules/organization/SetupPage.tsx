import { ArrowLeft } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { People } from '../access/People'
import { Roles } from '../access/Roles'
import { useCompanies } from '../tenancy/useCompanies'
import { AuditPage } from '../audit/AuditPage'
import { CustomFields } from '../employee/CustomFields'
import { DocumentTypes } from '../employee/DocumentTypes'
import { HolidaySetup } from '../attendance/HolidaySetup'
import { AttendanceRulesSetup } from '../attendance/AttendanceRulesSetup'
import { PunchRulesSetup } from '../attendance/PunchRulesSetup'
import { ShiftSetup } from '../attendance/ShiftSetup'
import { LeavePolicySetup } from '../leave/LeavePolicySetup'
import { LeaveTypeSetup } from '../leave/LeaveTypeSetup'
import { AnnouncementSetup } from '../selfservice/AnnouncementSetup'
import { PolicySetup } from '../selfservice/PolicySetup'
import { LetterSigning } from '../letters/LetterSigning'
import { LetterTemplates } from '../letters/LetterTemplates'
import { ChainsPage } from '../workflow/ChainsPage'
import { WordingPage } from '../notification/WordingPage'
import { SettingsPage } from '../company/SettingsPage'
import { meets, screenNeeds } from '../../app/moduleNeeds'
import { PageIcon } from '../../components/pageIcon'
import { SetupHub } from './SetupHub'
import { setupGroups } from './setupSections'
import { Branches, Departments, LegalEntities, SimpleList } from './sections'

// Each section with the permission needed to see it.
const sections = {
  shifts: { permission: 'attendance.setup', element: <ShiftSetup /> },
  holidays: { permission: 'attendance.setup', element: <HolidaySetup /> },
  'punch-rules': { permission: 'attendance.setup', element: <PunchRulesSetup /> },
  'attendance-rules': { permission: 'attendance.setup', element: <AttendanceRulesSetup /> },
  'leave-types': { permission: 'leave.setup', element: <LeaveTypeSetup /> },
  'leave-policies': { permission: 'leave.setup', element: <LeavePolicySetup /> },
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

const icons = new Map(setupGroups.flatMap((g) => g.sections.map((s) => [s.key, s.icon])))

/** The Setup front page, or one setup screen with a way back. The menu is in the app's frame. */
export function SetupPage() {
  const { t } = useTranslation()
  const { section = '' } = useParams()
  const company = useCompanies().data
  const allowed = (Object.keys(sections) as Section[]).filter(
    (key) => company?.permissions.includes(sections[key].permission) && meets(screenNeeds[`/setup/${key}`], company.modules),
  )
  const current = allowed.find((key) => key === section)
  if (!current) return <SetupHub />
  // A new key drops any half-filled form when the section changes.
  return (
    <div key={current} className="flex flex-col gap-6">
      <Link to="/setup" className="-mb-2 inline-flex w-fit items-center gap-1.5 text-sm font-medium text-muted-foreground hover:text-foreground">
        <ArrowLeft aria-hidden className="size-4 rtl:rotate-180" />
        {t('setup.backToSetup')}
      </Link>
      <PageIcon.Provider value={icons.get(current)}>{sections[current].element}</PageIcon.Provider>
    </div>
  )
}
