/** Days that stand out in the pattern: worked (filled), off (faint) and today (marigold). */
const FILLED = new Set([2, 3, 4, 5, 9, 10, 12, 16, 17, 18, 19, 23, 26, 30, 31, 32, 33, 37, 38, 39, 40, 44, 45, 46, 47, 51, 52, 53, 54, 58, 59, 60])
const TODAY = 25

/** The product's own pattern, a calendar of worked days. Decoration only; leave `today` out where text runs over it. */
export function MonthGrid({ className = '', today = true }: { className?: string; today?: boolean }) {
  const isToday = (i: number) => today && i === TODAY
  return (
    <svg aria-hidden viewBox="0 0 280 360" className={className} fill="currentColor">
      {Array.from({ length: 63 }, (_, i) => (
        <rect
          key={i}
          x={(i % 7) * 40 + 2}
          y={Math.floor(i / 7) * 40 + 2}
          width="34"
          height="34"
          rx="8"
          className={isToday(i) ? 'fill-highlight' : undefined}
          opacity={isToday(i) ? 1 : FILLED.has(i) ? 0.16 : 0.06}
        />
      ))}
    </svg>
  )
}
