import { ChevronRight, type LucideIcon } from 'lucide-react'
import { useId } from 'react'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'

export type HubGroup = { key: string; title: string; items: { key: string; to: string; icon: LucideIcon; title: string; hint: string }[] }

/** A front page of links under a few headings, as on Setup and Reports. On a wide screen the groups run down two columns, in the same order. */
export function HubGroups({ groups }: { groups: HubGroup[] }) {
  const id = useId()
  return (
    <div className="gap-6 xl:columns-2">
      {groups.map((group) => (
        <section key={group.key} aria-labelledby={`${id}-${group.key}`} className="mb-6 break-inside-avoid">
          <Card className="gap-0 overflow-hidden py-0">
            <h2 id={`${id}-${group.key}`} className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">
              {group.title}
            </h2>
            <ul className="divide-y">
              {group.items.map((item) => (
                <li key={item.key}>
                  <Link
                    to={item.to}
                    aria-label={item.title}
                    aria-describedby={`${id}-${group.key}-${item.key}`}
                    className="flex items-center gap-3.5 px-5 py-3 text-sm outline-none transition-colors hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset"
                  >
                    <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
                      <item.icon aria-hidden className="size-[1.125rem]" />
                    </span>
                    <span className="flex min-w-0 flex-1 flex-col">
                      <span className="font-semibold">{item.title}</span>
                      <span id={`${id}-${group.key}-${item.key}`} className="text-muted-foreground">
                        {item.hint}
                      </span>
                    </span>
                    <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />
                  </Link>
                </li>
              ))}
            </ul>
          </Card>
        </section>
      ))}
    </div>
  )
}
