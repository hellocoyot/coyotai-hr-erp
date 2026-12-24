import type { ReactNode } from 'react'
import { Avatar } from './Avatar'

/** A person in a table row: photo or initials, the name, and their number below it. */
export function PersonCell({ id, name, number, children }: { id: string; name: string; number: string; children?: ReactNode }) {
  return (
    <div className="flex min-w-0 items-center gap-3">
      <Avatar id={id} name={name} />
      <div className="min-w-0">
        <p className="font-semibold break-words text-foreground">{children ?? name}</p>
        <p className="text-muted-foreground">{number}</p>
      </div>
    </div>
  )
}
