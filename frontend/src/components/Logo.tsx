/** A simple text logo until there is a designed one. */
export function Logo({ name }: { name: string }) {
  return (
    <span className="flex items-center gap-2 text-lg font-semibold tracking-tight">
      <span aria-hidden className="grid size-8 place-items-center rounded-lg bg-primary text-base text-primary-foreground">
        {name.charAt(0)}
      </span>
      <span>{name}</span>
    </span>
  )
}
