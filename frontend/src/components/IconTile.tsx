import type { LucideIcon } from 'lucide-react'

/** The small coloured square with a picture that opens a line of a list. */
export function IconTile({ icon: Icon }: { icon: LucideIcon }) {
  return (
    <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
      <Icon className="size-5" />
    </span>
  )
}
