import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useCan } from '../tenancy/useCompanies'

/** Shown to people who may see the company's setup or people. */
export function SetupLink() {
  const { t } = useTranslation()
  const canSeeSetup = useCan('organization.view')
  const canSeePeople = useCan('members.view')
  if (!canSeeSetup && !canSeePeople) return null
  return (
    <Link to="/setup" className="rounded-md bg-teal-700 px-4 py-2 text-center font-medium text-white">
      {t('setup.title')}
    </Link>
  )
}
