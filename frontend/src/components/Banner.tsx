import type { ReactNode } from 'react'
import { MonthGrid } from './MonthGrid'

/** The dark band that opens a personal page: the person, a line about them, and what they can do. */
export function Banner({ picture, title, children, action }: { picture: ReactNode; title: ReactNode; children?: ReactNode; action?: ReactNode }) {
  return (
    <header className="relative overflow-hidden rounded-xl bg-rail text-white">
      <MonthGrid today={false} className="absolute -end-6 -top-6 h-[260%] max-sm:opacity-50 sm:end-6" />
      {/* Keeps the words readable where the pattern runs behind them. */}
      <div aria-hidden className="absolute inset-0 bg-linear-to-r from-rail via-rail/80 to-transparent rtl:bg-linear-to-l" />
      <div className="relative flex flex-wrap items-center justify-between gap-x-6 gap-y-5 p-5 sm:p-8">
        <div className="flex min-w-0 items-center gap-4 sm:gap-5">
          {picture}
          <div className="min-w-0">
            {title}
            <div className="mt-1 text-sm break-words text-rail-foreground">{children}</div>
          </div>
        </div>
        {action}
      </div>
    </header>
  )
}
