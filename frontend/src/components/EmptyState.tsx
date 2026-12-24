import { Inbox, type LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'

/** Shown where a list would be when there is nothing in it. */
export function EmptyState({ icon: Icon = Inbox, children }: { icon?: LucideIcon; children: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-xl border border-dashed border-input bg-card px-6 py-10 text-center">
      <span className="grid size-11 place-items-center rounded-full bg-accent text-accent-foreground">
        <Icon aria-hidden className="size-5" />
      </span>
      <p className="max-w-sm text-sm text-pretty text-muted-foreground">{children}</p>
    </div>
  )
}
