import { useQuery } from '@tanstack/react-query'
import type { TFunction } from 'i18next'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import type { TimeFormat } from '../company/format'
import { minutesText } from './attendanceValues'
import { shiftClock } from './shiftValues'

export type ExtraShift = components['schemas']['ExtraShiftView']

/** The extra shifts of the people I may see, latest first, and what is needed to add one. */
export const useExtraShifts = () =>
  useQuery({
    queryKey: ['attendance', 'extra-shifts'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/extra-shifts')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })

/** "Night, 10:00 PM to 6:00 AM" */
export const extraName = (t: TFunction, shift: ExtraShift['shift'], format: TimeFormat) =>
  t('time.extra.named', { name: shift.name, from: shiftClock(shift.startTime, format), to: shiftClock(shift.endTime, format) })

/** What it comes to: "Extra shift Night: 8h 00m overtime, waiting for approval". */
export function extraText(t: TFunction, extra: ExtraShift): string {
  const name = extra.shift.name
  if (extra.state !== 'WORKED') return t(`time.extra.state.${extra.state}`, { name })
  const counts =
    extra.countsAs === 'OVERTIME'
      ? t('time.extra.overtime', { time: minutesText(extra.overtimeMinutes) })
      : t(`time.extra.part.${extra.part}`, { time: minutesText(extra.workedMinutes) })
  return t(`time.extra.worked.${extra.approvalStatus}`, { name, counts })
}
