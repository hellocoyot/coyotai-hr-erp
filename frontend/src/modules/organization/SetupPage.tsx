import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router'
import { Card } from '@/components/ui/card'
import { PageHeader } from '../../components/PageHeader'
import { People } from '../access/People'
import { Roles } from '../access/Roles'
import { useCompanies } from '../tenancy/useCompanies'
import { Branches, Departments, LegalEntities, SimpleList } from './sections'

// Each section with the permission needed to see it.
const sections = {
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
  const { t } = useTranslation()
  const { section = '' } = useParams()
  const permissions = useCompanies().data?.permissions ?? []
  const allowed = (Object.keys(sections) as Section[]).filter((key) => permissions.includes(sections[key].permission))
  const current = allowed.find((key) => key === section) ?? allowed[0]
  if (!current) return null

  // A new key drops any half-filled form when the section or company changes.
  if (current === 'people') return <People key={current} />
  return (
    <div key={current} className="flex flex-col gap-5">
      <PageHeader title={t(`setup.tabs.${current}`)} />
      <Card className="max-w-2xl p-5">
        <div>{sections[current].element}</div>
      </Card>
    </div>
  )
}
