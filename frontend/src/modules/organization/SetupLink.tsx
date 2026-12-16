import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { api } from '../../api/client'

/** Shown to the admins of the company in use. The server checks again on every request. */
export function SetupLink() {
  const { t } = useTranslation()
  const mine = useQuery({
    queryKey: ['companies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/companies/mine')
      if (!data) throw new Error('companies unavailable')
      return data
    },
  })
  const active = mine.data?.companies.find((c) => c.id === mine.data.activeId)
  if (!active?.companyAdmin) return null
  return (
    <Link to="/setup" className="rounded-md bg-teal-700 px-4 py-2 text-center font-medium text-white">
      {t('setup.title')}
    </Link>
  )
}
