import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from 'cn'
import { Card } from '@/components/ui/card'
import { IconTile } from './IconTile'

/** One card with a line for each record. */
export function ListCard({ label, children }: { label?: string; children: ReactNode }) {
  return (
    <Card className="gap-0 overflow-hidden py-0">
      <ul aria-label={label} className="divide-y">
        {children}
      </ul>
    </Card>
  )
}

type Row = {
  icon: LucideIcon
  title: ReactNode
  /** The small labels after the title. */
  badges?: ReactNode
  actions?: ReactNode
  /** A switched-off record is shown in grey. */
  off?: boolean
  /** A short line: on a phone the picture goes and the buttons stay beside the name. Otherwise they move below it. */
  compact?: boolean
  children?: ReactNode
}

/** A line of a ListCard: a picture, the name with its details, and what can be done with it. */
export function ListRow({ icon, title, badges, actions, off, compact, children }: Row) {
  return (
    <li className={cn('flex gap-4 px-4 transition-colors hover:bg-muted/50 sm:px-5', compact ? 'items-center py-3' : 'items-start py-4')}>
      <span className={cn(compact && 'max-sm:hidden', off && 'opacity-50')}>
        <IconTile icon={icon} />
      </span>
      <div className={cn('flex min-h-10 min-w-0 flex-1 items-center justify-between gap-x-6 gap-y-3 max-sm:gap-x-3', !compact && 'flex-wrap')}>
        <div className={cn('min-w-0 flex-1 text-sm', !compact && 'basis-72 max-sm:basis-full', off && 'opacity-65')}>
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <h2 className="font-sans text-base leading-snug font-semibold break-words">{title}</h2>
            {badges}
          </div>
          {children}
        </div>
        {actions && <div className={cn('flex shrink-0 items-center gap-1', compact ? 'max-sm:has-[>button+button]:-me-2 max-sm:[&>button]:px-2' : 'max-w-full flex-wrap gap-2 max-sm:gap-1.5 max-sm:[&>button]:px-2.5')}>{actions}</div>}
      </div>
    </li>
  )
}
