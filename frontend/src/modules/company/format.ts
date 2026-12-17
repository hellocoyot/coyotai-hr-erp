export type DateFormat = 'DAY_MONTH_YEAR' | 'MONTH_DAY_YEAR' | 'YEAR_MONTH_DAY' | 'DAY_MONTH_NAME_YEAR'
export type TimeFormat = 'H12' | 'H24'

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']
const two = (value: number) => String(value).padStart(2, '0')

/** A business date ("2026-12-17") or a moment, shown the way the company chose. */
export function formatDate(value: string | Date, format: DateFormat): string {
  const whole = typeof value === 'string' ? /^(\d{4})-(\d{2})-(\d{2})$/.exec(value) : null
  const year = whole ? Number(whole[1]) : (value as Date).getFullYear()
  const month = whole ? Number(whole[2]) : (value as Date).getMonth() + 1
  const day = whole ? Number(whole[3]) : (value as Date).getDate()
  switch (format) {
    case 'DAY_MONTH_YEAR':
      return `${two(day)}/${two(month)}/${year}`
    case 'MONTH_DAY_YEAR':
      return `${two(month)}/${two(day)}/${year}`
    case 'YEAR_MONTH_DAY':
      return `${year}-${two(month)}-${two(day)}`
    case 'DAY_MONTH_NAME_YEAR':
      return `${two(day)} ${MONTHS[month - 1]} ${year}`
  }
}

export function formatTime(value: Date, format: TimeFormat): string {
  const hours = value.getHours()
  if (format === 'H24') return `${two(hours)}:${two(value.getMinutes())}`
  return `${hours % 12 === 0 ? 12 : hours % 12}:${two(value.getMinutes())} ${hours < 12 ? 'AM' : 'PM'}`
}
