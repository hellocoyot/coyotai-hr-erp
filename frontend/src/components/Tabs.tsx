import { useEffect, useRef, type ReactNode } from 'react'

type Item<T extends string> = { key: T; label: ReactNode }

/** Tabs across the top of a page. They scroll sideways on a phone instead of wrapping. */
export function Tabs<T extends string>({ label, items, value, onChange }: { label: string; items: Item<NoInfer<T>>[]; value: T; onChange: (key: T) => void }) {
  const list = useRef<HTMLDivElement>(null)
  // On a phone the chosen tab may be further along the row: bring it into sight, moving only the row.
  useEffect(() => {
    const row = list.current
    const chosen = row?.querySelector<HTMLElement>('[aria-selected="true"]')
    if (!row || !chosen) return
    const [a, b] = [row.getBoundingClientRect(), chosen.getBoundingClientRect()]
    row.scrollLeft += b.left + b.width / 2 - (a.left + a.width / 2)
  }, [value])
  return (
    <div ref={list} role="tablist" aria-label={label} className="-mx-4 flex gap-1 overflow-x-auto border-b px-4 [scrollbar-width:none] sm:mx-0 sm:px-0">
      {items.map((item) => (
        <button
          key={item.key}
          role="tab"
          type="button"
          aria-selected={value === item.key}
          className={`flex shrink-0 items-center gap-2 border-b-[3px] px-3 pt-2 pb-2.5 text-sm font-semibold whitespace-nowrap outline-none transition-colors focus-visible:bg-accent sm:px-4 ${
            value === item.key ? 'border-primary text-foreground' : 'border-transparent text-muted-foreground hover:border-input hover:text-foreground'
          }`}
          onClick={() => onChange(item.key)}
        >
          {item.label}
        </button>
      ))}
    </div>
  )
}

/** A small choice between ways to look at the same thing. */
export function Segments<T extends string>({ label, items, value, onChange }: { label: string; items: Item<NoInfer<T>>[]; value: T; onChange: (key: T) => void }) {
  return (
    <div role="group" aria-label={label} className="flex w-fit max-w-full flex-wrap gap-1 rounded-lg bg-secondary p-1">
      {items.map((item) => (
        <button
          key={item.key}
          type="button"
          aria-pressed={value === item.key}
          className={`rounded-md px-3 py-1.5 text-sm font-semibold whitespace-nowrap outline-none transition-colors focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:py-2 ${
            value === item.key ? 'bg-background text-accent-foreground shadow-xs' : 'text-muted-foreground hover:text-foreground'
          }`}
          onClick={() => onChange(item.key)}
        >
          {item.label}
        </button>
      ))}
    </div>
  )
}
