import { useTranslation } from 'react-i18next'
import { Download } from 'lucide-react'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import type { LetterView } from './letterValues'

/** Letters that were made, newest first, each with its download link. */
export function LetterList({ items, showPerson }: { items: LetterView[]; showPerson: boolean }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return (
    <ul className="divide-y">
      {items.map((l) => (
        <li key={l.id} className="flex items-start justify-between gap-3 px-4 py-3.5 sm:px-5">
          <div className="min-w-0">
            <p className="font-medium break-words">
              {l.reference} <span className="font-normal text-muted-foreground">· {t(`letters.kind.${l.kind}`)}</span>
              {l.emailed && (
                <Badge variant="outline" className="ms-2 align-middle">
                  {t('letters.emailedTag')}
                </Badge>
              )}
            </p>
            {showPerson && (
              <p className="text-sm">
                <Link className="underline-offset-4 hover:underline" to={`/people/employees/${l.employeeId}?tab=letters`}>
                  {l.employeeName}
                </Link>{' '}
                <span className="text-muted-foreground">({l.employeeNumber})</span>
              </p>
            )}
            <p className="text-sm text-muted-foreground">
              {formatDate(l.issuedOn, dateFormat)}
              {l.madeBy && ` · ${t('letters.madeBy', { who: l.madeBy })}`}
            </p>
          </div>
          <a className="shrink-0 rounded-md p-2 hover:bg-muted" href={`/api/v1/letters/${l.id}/file`} download aria-label={t('letters.download', { reference: l.reference })}>
            <Download className="size-4" aria-hidden />
          </a>
        </li>
      ))}
    </ul>
  )
}
