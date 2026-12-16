import { useTranslation } from 'react-i18next'
import { Link, NavLink, useParams } from 'react-router'
import { CompanySwitcher } from '../tenancy/CompanySwitcher'
import { Branches, Departments, LegalEntities, SimpleList } from './sections'

const sections = {
  'legal-companies': <LegalEntities />,
  branches: <Branches />,
  departments: <Departments />,
  'job-titles': <SimpleList kind="designations" />,
  grades: <SimpleList kind="grades" />,
  categories: <SimpleList kind="employee_categories" />,
  'employment-types': <SimpleList kind="employment_types" />,
}
type Section = keyof typeof sections

export function SetupPage({ product }: { product: string }) {
  const { t } = useTranslation()
  const { section = '' } = useParams()
  const current: Section = section in sections ? (section as Section) : 'legal-companies'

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
        {Object.keys(sections).map((key) => (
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
      <div key={current}>{sections[current]}</div>
    </main>
  )
}
