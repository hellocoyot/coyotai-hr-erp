import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useCompanies } from '../modules/tenancy/useCompanies'
import { meets, screenNeeds } from './moduleNeeds'

/** Shows a screen only while its modules are on for the company; otherwise the Home page. The server refuses it too. */
export function ModuleScreen({ path, home, children }: { path: string; home: ReactNode; children: ReactNode }) {
  const { t } = useTranslation()
  const companies = useCompanies()
  const need = screenNeeds[path]
  if (!need) return children
  if (companies.isPending) return <p role="status">{t('app.loading')}</p>
  if (companies.data && !meets(need, companies.data.modules)) return home
  return children
}
