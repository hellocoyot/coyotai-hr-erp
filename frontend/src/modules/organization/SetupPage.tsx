import { useTranslation } from 'react-i18next'
import { Link, NavLink, useParams } from 'react-router'
import { People } from '../access/People'
import { Roles } from '../access/Roles'
import { CompanySwitcher } from '../tenancy/CompanySwitcher'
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

export function SetupPage({ product }: { product: string }) {
  const { t } = useTranslation()
  const { section = '' } = useParams()
  const permissions = useCompanies().data?.permissions ?? []
  const allowed = (Object.keys(sections) as Section[]).filter((key) => permissions.includes(sections[key].permission))
  const current = allowed.find((key) => key === section) ?? allowed[0]

  return (
    <main className="mx-auto flex min-h-svh w-full max-w-xl flex-col gap-4 p-4">
      <header className="flex items-center justify-between gap-3">
        <span className="font-semibold text-teal-700">{product}</span>
        <Link to="/" className="text-sm text-teal-700 underline">
          {t('setup.back')}
        </Link>
      </header>
      <h1 className="text-2xl font-semibold">{t('setup.title')}</h1>
      <CompanySwitcher />
      <nav className="flex flex-wrap gap-2">
        {allowed.map((key) => (
          <NavLink
            key={key}
            to={`/setup/${key}`}
            className={`rounded-full border px-3 py-1 text-sm ${
              key === current ? 'border-teal-700 bg-teal-700 text-white' : 'border-gray-300'
            }`}
          >
            {t(`setup.tabs.${key}`)}
          </NavLink>
        ))}
      </nav>
      {/* A new key drops any half-filled form when the section changes. */}
      <div key={current}>{current && sections[current].element}</div>
    </main>
  )
}
