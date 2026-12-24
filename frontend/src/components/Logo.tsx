/** The text logo: the first letter of the product's name in a tile, with a marigold dot, and the name itself. */
export function Logo({ name, onDark = false }: { name: string; onDark?: boolean }) {
  return (
    <span className="flex items-center gap-2.5 font-display text-xl font-bold tracking-tight">
      <span
        aria-hidden
        className={`relative grid size-8 place-items-center rounded-lg text-lg leading-none ${onDark ? 'bg-white text-rail' : 'bg-primary text-primary-foreground'}`}
      >
        {name.charAt(0)}
        <span className={`absolute -end-1 -top-1 size-3 rounded-full border-2 bg-highlight ${onDark ? 'border-rail' : 'border-background'}`} />
      </span>
      <span>{name}</span>
    </span>
  )
}
