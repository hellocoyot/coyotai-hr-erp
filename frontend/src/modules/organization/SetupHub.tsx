import { useTranslation } from 'react-i18next'
import { useCompanies } from '../tenancy/useCompanies'
import { setupGroupsFor } from './setupSections'
import { HubGroups } from '../../components/HubGroups'
import { PageHeader } from '../../components/PageHeader'

/** The Setup front page: every setup screen the person may open, under a few headings. */
export function SetupHub() {
  const { t } = useTranslation()
  const company = useCompanies().data
  const groups = setupGroupsFor(company?.permissions ?? [], company?.modules ?? []).map((group) => ({
    key: group.key,
    title: t(`setup.groups.${group.key}`),
    items: group.sections.map((s) => ({ key: s.key, to: `/setup/${s.key}`, icon: s.icon, title: t(`setup.tabs.${s.key}`), hint: t(`setup.hint.${s.key}`) })),
  }))
  return (
    <>
      <PageHeader title={t('setup.title')} />
      <HubGroups groups={groups} />
    </>
  )
}
