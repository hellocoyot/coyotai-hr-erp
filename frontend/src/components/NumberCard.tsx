import { ChevronRight, type LucideIcon } from 'lucide-react'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'

/** One headline number; with an address the whole box opens that page, and it stands out while something waits. */
export function NumberCard({ label, value, icon: Icon, testId, to }: { label: string; value: number; icon: LucideIcon; testId?: string; to?: string }) {
  const title = <h2 className="font-sans text-sm leading-snug font-medium text-muted-foreground">{label}</h2>
  return (
    <Card className={`relative justify-between gap-4 p-4 sm:p-5 ${to ? 'transition-colors hover:border-primary/40 hover:bg-accent/40' : ''}`} data-testid={testId}>
      <div className="flex items-start justify-between gap-3">
        {to ? (
          <Link className="after:absolute after:inset-0 after:rounded-xl" to={to}>
            {title}
          </Link>
        ) : (
          title
        )}
        <span aria-hidden className={`grid size-9 shrink-0 place-items-center rounded-lg max-sm:hidden ${to && value > 0 ? 'bg-warning-soft text-warning' : 'bg-accent text-accent-foreground'}`}>
          <Icon className="size-[1.125rem]" />
        </span>
      </div>
      <p className="flex items-end justify-between font-display text-4xl leading-none font-bold tracking-tight">
        {value}
        {to && <ChevronRight aria-hidden className="size-5 text-muted-foreground rtl:rotate-180" />}
      </p>
    </Card>
  )
}
