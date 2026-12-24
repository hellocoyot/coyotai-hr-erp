import { Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { useCan, useModulesOn } from '../tenancy/useCompanies'
import { exportUrl } from './exportUrl'

/** A link that downloads a report as an Excel file. The server checks the permission and writes the audit entry. */
export function ExportButton({
  report,
  permission,
  filters = {},
}: {
  report: string
  permission: string
  /** Report filters to apply, by name; empty values are left out. */
  filters?: Record<string, string>
}) {
  const { t } = useTranslation()
  const allowed = useCan(permission)
  const hasReports = useModulesOn('reports')
  if (!allowed || !hasReports) return null
  return (
    <Button asChild variant="outline">
      <a href={exportUrl(report, filters)} download>
        <Download aria-hidden />
        {t('reports.exportExcel')}
      </a>
    </Button>
  )
}
