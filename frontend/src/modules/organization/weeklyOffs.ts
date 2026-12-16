export type Off = { dayOfWeek: number; weeks: number[]; halfDay: boolean }

export const DAYS = [1, 2, 3, 4, 5, 6, 7]
export const WEEKS = [1, 2, 3, 4, 5]

/** Form values hold, for each day, how much is off and in which weeks. */
export function offsToForm(offs: Off[]): Record<string, string> {
  const values: Record<string, string> = {}
  for (const day of DAYS) {
    const off = offs.find((o) => o.dayOfWeek === day)
    values[`off${day}`] = off ? (off.halfDay ? 'half' : 'full') : ''
    values[`weeks${day}`] = (off?.weeks ?? WEEKS).join('')
  }
  return values
}

export function formToOffs(values: Record<string, string>): Off[] {
  return DAYS.filter((day) => values[`off${day}`] && values[`weeks${day}`]).map((day) => ({
    dayOfWeek: day,
    halfDay: values[`off${day}`] === 'half',
    weeks: [...values[`weeks${day}`]].map(Number),
  }))
}
