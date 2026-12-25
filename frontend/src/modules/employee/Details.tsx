import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'

/** A titled card of label/value pairs, side by side or, with `list`, one to a line. A missing value reads "Not given". */
export function Details({ title, rows, action, intro, list = false }: { title: string; rows: [string, string | undefined][]; action?: React.ReactNode; intro?: string; list?: boolean }) {
  const { t } = useTranslation()
  return (
    <Card className="@container gap-0 py-0">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b px-5 py-4">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{title}</h2>
          {intro && <p className="text-sm text-muted-foreground">{intro}</p>}
        </div>
        {action}
      </div>
      <dl className={list ? 'divide-y px-5 py-1.5' : 'grid grid-cols-2 gap-x-6 gap-y-5 p-5 @2xl:grid-cols-3 @5xl:grid-cols-4'}>
        {rows.map(([label, value]) => (
          <div key={label} className={list ? `grid items-baseline gap-x-4 gap-y-0.5 py-3 @md:grid-cols-[9.5rem_1fr] ${value && value.length > 15 ? '' : 'grid-cols-[2fr_3fr]'}` : `min-w-0 ${value && value.length > 18 ? '@max-md:col-span-2' : ''}`}>
            <dt className="text-sm text-muted-foreground">{label}</dt>
            <dd className={`font-medium whitespace-pre-line ${list ? 'min-w-0 wrap-anywhere' : 'mt-0.5 break-words'}`}>{value || <span className="font-normal text-muted-foreground">{t('employees.notGiven')}</span>}</dd>
          </div>
        ))}
      </dl>
    </Card>
  )
}
