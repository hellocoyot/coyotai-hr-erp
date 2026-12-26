import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Skeleton } from '@/components/ui/skeleton'
import { formatDate, type DateFormat } from '../company/format'
import { daysText, refusedText } from './leaveValues'
import type { BalanceLine, Kind } from './myLeaveValues'

/** One kind of leave and what is left of it; tap it to see how that comes about. */
export function BalanceCard({ kind, format, open }: { kind: Kind; format: DateFormat; open: () => void }) {
  const { t } = useTranslation()
  const b = kind.balance!
  const notes = [
    b.taken > 0 && t('leave.mine.taken', { days: daysText(t, b.taken) }),
    b.waiting > 0 && t('leave.mine.waiting', { days: daysText(t, b.waiting) }),
    b.toCome > 0 && t(b.yearStart ? 'leave.mine.toCome' : 'leave.mine.toComeLater', { days: daysText(t, b.toCome) }),
    !!b.expiring && b.expiringOn && t(kind.earned ? 'leave.mine.useBy' : 'leave.mine.expiring', { days: daysText(t, b.expiring), date: formatDate(b.expiringOn, format) }),
    kind.usableFrom && t('leave.mine.usableFrom', { date: formatDate(kind.usableFrom, format) }),
  ].filter(Boolean)
  return (
    <button
      type="button"
      onClick={open}
      className="flex min-w-0 flex-col rounded-xl border bg-card px-4 py-3.5 text-start shadow-xs transition-colors outline-none hover:border-primary/40 focus-visible:ring-2 focus-visible:ring-ring"
    >
      <span className="text-sm font-medium break-words">{kind.name}</span>
      <span className="mt-1 font-display text-2xl leading-tight font-bold tracking-tight tabular-nums">
        {b.available} <span className="font-sans text-sm font-normal tracking-normal text-muted-foreground">{t('leave.mine.left')}</span>
      </span>
      {notes.map((note) => (
        <span key={String(note)} className="mt-0.5 text-xs text-muted-foreground">
          {note}
        </span>
      ))}
    </button>
  )
}

/** What the balance is made of, the latest on top. */
export function BalanceLines({ kind, format, queryKey, load }: { kind: Kind; format: DateFormat; queryKey: string[]; load: () => Promise<BalanceLine[]> }) {
  const { t } = useTranslation()
  const lines = useQuery({ queryKey, queryFn: load })
  const b = kind.balance!
  const usable = kind.earned?.filter((e) => e.left > 0 && !e.expired).sort((a, z) => a.until.localeCompare(z.until))
  return (
    <div className="flex flex-col gap-3 px-5 pb-6 text-sm">
      {b.yearStart && b.yearEnd && (
        <p className="-mt-3 text-muted-foreground">{t('leave.mine.yearOf', { from: formatDate(b.yearStart, format), to: formatDate(b.yearEnd, format) })}</p>
      )}
      {!!usable?.length && (
        <section aria-label={t('leave.mine.earned')} className="-mt-3 rounded-xl border p-4">
          <h3 className="font-semibold">{t('leave.mine.earned')}</h3>
          <ul className="mt-1 flex flex-col gap-1 tabular-nums">
            {usable.map((e, i) => (
              <li key={i}>{t('leave.mine.useBy', { days: daysText(t, e.left), date: formatDate(e.until, format) })}</li>
            ))}
          </ul>
        </section>
      )}
      {lines.isPending && <Skeleton className="h-32 w-full" />}
      {lines.isError && <p role="alert">{refusedText(t, lines.error)}</p>}
      {lines.data?.length === 0 && <p className="text-muted-foreground">{t(b.yearStart ? 'leave.mine.lines.none' : 'leave.mine.lines.noneEver')}</p>}
      <ul className="divide-y">
        {lines.data?.map((line, i) => (
          <li key={i} className="flex items-baseline justify-between gap-4 py-2.5">
            <span>
              {t(kind.earned && line.kind === 'EXPIRED' ? 'leave.mine.lines.notUsed' : `leave.mine.lines.${line.kind}`)}
              <span className="block text-muted-foreground tabular-nums">{formatDate(line.date, format)}</span>
              {line.usableUntil && line.days > 0 && <span className="block text-muted-foreground tabular-nums">{t('leave.mine.lines.until', { date: formatDate(line.usableUntil, format) })}</span>}
              {line.note && <span className="block break-words text-muted-foreground">{line.note}</span>}
            </span>
            <span className={`font-semibold tabular-nums ${line.days < 0 ? 'text-danger' : 'text-success'}`} dir="ltr">
              {line.days > 0 ? '+' : '−'}
              {Math.abs(line.days)}
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}
