import type { LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from 'cn'
import { Card } from '@/components/ui/card'
import { IconTile } from './IconTile'

type Props = {
  icon: LucideIcon
  title: ReactNode
  about?: ReactNode
  /** Beside the title, such as a year to choose. */
  action?: ReactNode
  /** The band at the bottom, for the buttons of this part. */
  footer?: ReactNode
  /** Off for a list that runs to the edges of the card. */
  padded?: boolean
  className?: string
  children?: ReactNode
}

/** One part of a settings page: a picture and a title, what belongs to it, and its buttons at the bottom. */
export function SectionCard({ icon, title, about, action, footer, padded = true, className, children }: Props) {
  return (
    <Card className={cn('gap-0 overflow-hidden py-0', className)}>
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3 border-b px-4 py-4 sm:px-5">
        <div className="flex min-w-0 flex-1 basis-64 items-center gap-3.5">
          <IconTile icon={icon} />
          <div className="min-w-0">
            <h2 className="text-[1.0625rem] leading-snug font-semibold break-words">{title}</h2>
            {about && <div className="text-sm text-pretty text-muted-foreground">{about}</div>}
          </div>
        </div>
        {action}
      </div>
      <div className={cn('flex flex-1 flex-col', padded && 'gap-4 p-4 sm:p-5')}>{children}</div>
      {footer && <div className="flex flex-wrap items-center gap-3 border-t bg-muted/60 px-4 py-3 sm:px-5">{footer}</div>}
    </Card>
  )
}

/** Save for a long page: it stays in sight at the bottom of the screen, with what is wrong beside it. */
export function SaveBar({ problem, children }: { problem?: string; children: ReactNode }) {
  return (
    <div className="sticky bottom-3 z-10 flex flex-wrap items-center gap-x-4 gap-y-2 rounded-xl border bg-card px-4 py-3 shadow-lg sm:px-5">
      {children}
      {problem && (
        <p role="alert" className="min-w-0 flex-1 basis-56 text-sm text-destructive">
          {problem}
        </p>
      )}
    </div>
  )
}
