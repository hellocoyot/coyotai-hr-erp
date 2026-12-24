import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Logo } from './Logo'
import { MonthGrid } from './MonthGrid'

/** The pages used before signing in: the form, beside a panel with the product's pattern on a wide screen. */
export function Page({ product, title, children }: { product: string; title: string; children: ReactNode }) {
  const { t } = useTranslation()
  return (
    <main className="grid min-h-svh bg-background lg:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
      <div className="flex flex-col px-5 py-6 sm:px-10 sm:py-8">
        <Logo name={product} />
        <div className="mx-auto flex w-full max-w-sm flex-1 flex-col justify-center gap-6 py-10">
          <h1 className="text-3xl font-bold tracking-tight">{title}</h1>
          {children}
        </div>
      </div>
      <aside className="relative hidden overflow-hidden bg-rail text-white lg:block">
        <MonthGrid className="absolute -end-10 -top-10 h-[115%]" />
        <div aria-hidden className="absolute inset-x-0 bottom-0 h-3/5 bg-linear-to-t from-rail via-rail/90 to-transparent" />
        <p className="absolute start-12 bottom-12 max-w-md pe-6 font-display text-4xl leading-tight font-semibold text-balance">{t('app.tagline')}</p>
      </aside>
    </main>
  )
}
