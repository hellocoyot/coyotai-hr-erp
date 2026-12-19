import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'

/** A titled card of label/value rows. A missing value reads "Not given". */
export function Details({ title, rows, action, intro }: { title: string; rows: [string, string | undefined][]; action?: React.ReactNode; intro?: string }) {
  const { t } = useTranslation()
  return (
    <Card className="gap-3 p-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="font-semibold">{title}</h2>
          {intro && <p className="text-sm text-muted-foreground">{intro}</p>}
        </div>
        {action}
      </div>
      <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-2">
        {rows.map(([label, value]) => (
          <div key={label} className="min-w-0">
            <dt className="text-sm text-muted-foreground">{label}</dt>
            <dd className="break-words whitespace-pre-line">{value || <span className="text-muted-foreground">{t('employees.notGiven')}</span>}</dd>
          </div>
        ))}
      </dl>
    </Card>
  )
}
