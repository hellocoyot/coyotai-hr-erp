import { Download } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { useCan } from '../tenancy/useCompanies'

/** A link that downloads a report as an Excel file. The server checks the permission and writes the audit entry. */
export function ExportButton({ report, permission }: { report: string; permission: string }) {
  const { t } = useTranslation()
  if (!useCan(permission)) return null
  return (
    <Button asChild variant="outline">
      <a href={`/api/v1/reports/${report}/export?format=xlsx`} download>
        <Download aria-hidden />
        {t('reports.exportExcel')}
      </a>
    </Button>
  )
}
