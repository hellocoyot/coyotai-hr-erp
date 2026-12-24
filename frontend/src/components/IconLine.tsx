import { ChevronRight, Download, type LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router'

const TONES = {
  plain: 'bg-accent text-accent-foreground',
  new: 'bg-highlight text-highlight-foreground',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
}

/** One line of a list in a card: an icon, the words, and an arrow to a page or a download. */
export function IconLine({ icon: Icon, tone = 'plain', to, file, detail, children }: { icon: LucideIcon; tone?: keyof typeof TONES; to?: string; file?: string; detail?: string; children: ReactNode }) {
  const look = 'flex items-center gap-3.5 px-5 py-3 font-medium transition-colors hover:bg-accent/50'
  const inside = (
    <>
      <span aria-hidden className={`grid size-9 shrink-0 place-items-center rounded-lg ${TONES[tone]}`}>
        <Icon className="size-[1.125rem]" />
      </span>
      <span className="min-w-0 flex-1 break-words">
        {children}
        {detail && <span className="mt-0.5 block font-normal text-muted-foreground">{detail}</span>}
      </span>
      {file ? <Download aria-hidden className="size-4 shrink-0 text-muted-foreground" /> : <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />}
    </>
  )
  return (
    <li>
      {file ? (
        <a className={look} href={file} download>
          {inside}
        </a>
      ) : (
        <Link className={look} to={to ?? '/'}>
          {inside}
        </Link>
      )}
    </li>
  )
}
