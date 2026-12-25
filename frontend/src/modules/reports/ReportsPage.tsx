import { useQuery } from '@tanstack/react-query'
import { ChartColumn } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { HubGroups } from '../../components/HubGroups'
import { PageHeader } from '../../components/PageHeader'
import { PageIcon } from '../../components/pageIcon'
import { groupReports, reportIcon } from './reportGroups'
import { ReportView } from './ReportView'

/** Reports: every report the person may see, by subject; with a report in the address, that report. */
export function ReportsPage() {
  const { t } = useTranslation()
  const { code } = useParams()
  const reports = useQuery({
    queryKey: ['reports', 'list'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/reports')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const current = reports.data?.find((r) => r.code === code)
  // A new key starts each report with its own filters and columns.
  if (current) {
    return (
      <PageIcon.Provider value={reportIcon(current.code)}>
        <ReportView key={current.code} info={current} />
      </PageIcon.Provider>
    )
  }
  const groups = groupReports(reports.data ?? []).map((group) => ({
    key: group.key,
    title: t(`reports.group.${group.key}`),
    items: group.reports.map((r) => ({
      key: r.code,
      to: `/reports/${r.code}`,
      icon: reportIcon(r.code),
      title: t(`reports.def.${r.code}`, r.label),
      // A report without a note of its own yet says what it shows.
      hint: t(`reports.hint.${r.code}`, r.columns.filter((c) => c.byDefault).map((c) => t(`reports.col.${r.code}.${c.key}`, c.label)).join(', ')),
    })),
  }))
  return (
    <>
      <PageHeader title={t('reports.title')} description={t('reports.about')} />
      {reports.isPending && <Skeleton className="h-64 w-full" />}
      {reports.isError && <p role="alert">{t('error.unknown')}</p>}
      {reports.isSuccess && groups.length === 0 && <EmptyState icon={ChartColumn}>{t('reports.noneAllowed')}</EmptyState>}
      {groups.length > 0 && <HubGroups groups={groups} />}
    </>
  )
}
