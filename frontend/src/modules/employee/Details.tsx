import type { LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { SectionCard } from '../../components/SectionCard'

type Props = {
  icon: LucideIcon
  title: string
  rows: [string, string | undefined][]
  action?: React.ReactNode
  intro?: string
  list?: boolean
}

/** A titled card of label/value pairs, side by side or, with `list`, one to a line. A missing value reads "Not given". */
export function Details({ icon, title, rows, action, intro, list = false }: Props) {
  const { t } = useTranslation()
  return (
    <SectionCard icon={icon} title={title} about={intro} action={action} padded={false}>
      <div className="@container">
        <dl className={list ? 'divide-y px-4 py-1.5 sm:px-5' : 'grid grid-cols-2 gap-x-6 gap-y-5 p-4 sm:p-5 @2xl:grid-cols-3 @5xl:grid-cols-4'}>
          {rows.map(([label, value]) => (
            <div key={label} className={list ? `grid items-baseline gap-x-4 gap-y-0.5 py-3 @md:grid-cols-[9.5rem_1fr] ${value && value.length > 15 ? '' : 'grid-cols-[2fr_3fr]'}` : `min-w-0 ${value && value.length > 18 ? '@max-md:col-span-2' : ''}`}>
              <dt className="text-sm text-muted-foreground">{label}</dt>
              <dd className={`font-medium whitespace-pre-line ${list ? 'min-w-0 wrap-anywhere' : 'mt-0.5 break-words'}`}>{value || <span className="font-normal text-muted-foreground">{t('employees.notGiven')}</span>}</dd>
            </div>
          ))}
        </dl>
      </div>
    </SectionCard>
  )
}
