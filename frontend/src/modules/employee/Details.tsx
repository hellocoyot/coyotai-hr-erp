import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'

/** A titled card of label/value rows. A missing value reads "Not given". */
export function Details({ title, rows, action, intro }: { title: string; rows: [string, string | undefined][]; action?: React.ReactNode; intro?: string }) {
  const { t } = useTranslation()
  return (
    <Card className="gap-3 p-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{title}</h2>
          {intro && <p className="text-sm text-muted-foreground">{intro}</p>}
        </div>
        {action}
      </div>
      <dl className="grid grid-cols-2 gap-x-6 gap-y-4 sm:gap-x-8 lg:grid-cols-3">
        {rows.map(([label, value]) => (
          <div key={label} className={`min-w-0 ${value && value.length > 18 ? 'max-sm:col-span-2' : ''}`}>
            <dt className="text-sm text-muted-foreground">{label}</dt>
            <dd className="mt-0.5 font-medium break-words whitespace-pre-line">{value || <span className="font-normal text-muted-foreground">{t('employees.notGiven')}</span>}</dd>
          </div>
        ))}
      </dl>
    </Card>
  )
}
