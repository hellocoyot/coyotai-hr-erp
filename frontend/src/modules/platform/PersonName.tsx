import type { ReactNode } from 'react'
import { initials } from '../../app/initials'

/** A person of the platform or of a company: their initials, name and email. */
export function PersonName({ name, email, note, off }: { name: string; email: string; note?: ReactNode; off?: boolean }) {
  return (
    <div className="flex min-w-0 flex-1 items-center gap-3">
      <span aria-hidden className={`grid size-10 shrink-0 place-items-center rounded-full text-sm font-semibold ${off ? 'bg-muted text-muted-foreground' : 'bg-accent text-accent-foreground'}`}>
        {initials(name)}
      </span>
      <div className="min-w-0">
        <p className="leading-snug font-semibold break-words">
          {name}
          {note && <span className="font-normal text-muted-foreground"> {note}</span>}
        </p>
        <p className="text-sm break-words text-muted-foreground">{email}</p>
      </div>
    </div>
  )
}
