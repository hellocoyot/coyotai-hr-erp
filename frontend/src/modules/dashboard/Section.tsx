import { type ReactNode, useId } from 'react'

/** A part of the dashboard under its own heading, with its boxes side by side where there is room. */
export function Section({ title, className, children }: { title: string; className: string; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="text-lg font-semibold">
        {title}
      </h2>
      <div className={`grid gap-3 sm:gap-4 ${className}`}>{children}</div>
    </section>
  )
}
