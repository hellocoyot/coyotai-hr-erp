import type { LucideIcon } from 'lucide-react'
import { type ReactNode, useContext } from 'react'
import { PageIcon } from './pageIcon'

function Picture({ icon: Icon }: { icon: LucideIcon }) {
  return (
    <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-xl bg-rail text-white max-sm:size-10 max-sm:rounded-lg">
      <Icon className="size-6 max-sm:size-5" />
    </span>
  )
}

export function PageHeader({ title, description, action }: { title: string; description?: string; action?: ReactNode }) {
  const icon = useContext(PageIcon)
  return (
    <header className="flex flex-wrap items-center justify-between gap-x-6 gap-y-4">
      <div className={`flex min-w-0 gap-4 sm:flex-1 sm:basis-60 ${description ? 'items-start' : 'items-center'}`}>
        {icon && <Picture icon={icon} />}
        <div className="min-w-0">
          <h1 className="text-[1.75rem] leading-tight font-bold tracking-tight break-words">{title}</h1>
          {description && <p className="mt-1 max-w-2xl text-sm text-pretty text-muted-foreground">{description}</p>}
        </div>
      </div>
      {action}
    </header>
  )
}
