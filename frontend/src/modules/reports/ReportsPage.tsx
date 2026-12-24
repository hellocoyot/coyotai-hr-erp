import { useQuery } from '@tanstack/react-query'
import { ChartColumn, ChevronRight } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { PageHeader } from '../../components/PageHeader'
import { groupReports } from './reportGroups'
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
  if (current) return <ReportView key={current.code} info={current} />
  return (
    <>
      <PageHeader title={t('reports.title')} description={t('reports.about')} />
      {reports.isPending && <Skeleton className="h-64 w-full" />}
      {reports.isError && <p role="alert">{t('error.unknown')}</p>}
      {reports.data && reports.data.length === 0 && <EmptyState icon={ChartColumn}>{t('reports.noneAllowed')}</EmptyState>}
      {reports.data && (
        <div className="gap-5 empty:hidden lg:columns-2">
          {groupReports(reports.data).map(({ key, icon: Icon, reports: items }) => (
            <Card key={key} className="mb-5 break-inside-avoid gap-0 overflow-hidden py-0">
              <h2 className="flex items-center gap-2.5 border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">
                <Icon aria-hidden className="size-[1.125rem] text-primary" />
                {t(`reports.group.${key}`)}
              </h2>
              <ul className="divide-y text-sm">
                {items.map((report) => (
                  <li key={report.code}>
                    <Link to={`/reports/${report.code}`} aria-labelledby={`report-${report.code}`} aria-describedby={`shows-${report.code}`} className="flex items-center gap-3 px-5 py-3.5 transition-colors hover:bg-accent/50">
                      <span className="min-w-0 flex-1">
                        <span id={`report-${report.code}`} className="block font-semibold">{t(`reports.def.${report.code}`, report.label)}</span>
                        <span id={`shows-${report.code}`} className="line-clamp-1 text-muted-foreground">
                          {report.columns
                            .filter((c) => c.byDefault)
                            .map((c) => t(`reports.col.${report.code}.${c.key}`, c.label))
                            .join(', ')}
                        </span>
                      </span>
                      <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />
                    </Link>
                  </li>
                ))}
              </ul>
            </Card>
          ))}
        </div>
      )}
    </>
  )
}
