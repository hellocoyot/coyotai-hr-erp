import { Download, FileText } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { type Column, DataTable } from '../../components/DataTable'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonCell } from '../employee/PersonCell'
import type { LetterView } from './letterValues'

/** Letters that were made, newest first, each with its download link. */
export function LetterList({ items, showPerson }: { items: LetterView[]; showPerson: boolean }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const columns: Column<LetterView>[] = [
    {
      key: 'letter',
      head: t('letters.col.letter'),
      main: true,
      cell: (l) => (
        <div className="flex items-center gap-3">
          <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
            <FileText className="size-5" />
          </span>
          <div className="min-w-0">
            <p className="font-semibold break-words">{t(`letters.kind.${l.kind}`)}</p>
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-muted-foreground">
              {l.reference}
              {l.emailed && <Badge variant="success">{t('letters.emailedTag')}</Badge>}
            </p>
          </div>
        </div>
      ),
    },
    {
      key: 'person',
      head: t('letters.col.person'),
      full: true,
      cell: (l) => (
        <PersonCell id={l.employeeId} name={l.employeeName} number={l.employeeNumber}>
          <Link className="underline-offset-4 hover:underline" to={`/people/employees/${l.employeeId}?tab=letters`}>
            {l.employeeName}
          </Link>
        </PersonCell>
      ),
    },
    { key: 'date', head: t('letters.col.date'), cell: (l) => formatDate(l.issuedOn, dateFormat) },
    { key: 'madeBy', head: t('letters.col.madeBy'), cell: (l) => l.madeBy || null },
    {
      key: 'file',
      head: t('letters.col.file'),
      full: true,
      number: true,
      cell: (l) => (
        <Button asChild variant="outline" size="sm">
          <a href={`/api/v1/letters/${l.id}/file`} download aria-label={t('letters.download', { reference: l.reference })}>
            <Download aria-hidden />
            {t('letters.col.download')}
          </a>
        </Button>
      ),
    },
  ]
  return <DataTable label={t('letters.title')} columns={showPerson ? columns : columns.filter((c) => c.key !== 'person')} rows={items} rowKey={(l) => l.id} />
}
