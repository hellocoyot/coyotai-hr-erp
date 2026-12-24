import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Field } from '../../components/Form'
import type { DayView } from './attendanceValues'

/** What HR can do on one day of the list: mark a missing punch Absent, or decide work on a day off. */
export function DayActions({ day, canManage }: { day: DayView; canManage: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [marking, setMarking] = useState(false)
  const [reason, setReason] = useState('')
  const who = { employeeId: day.employeeId, date: day.date }
  const act = useMutation({
    mutationFn: async (approve: boolean | null) => {
      const { error, response } =
        approve === null
          ? await api.POST('/api/v1/attendance/days/absent', { body: { ...who, reason: reason.trim() } })
          : await api.POST('/api/v1/attendance/days/reward', { body: { ...who, approve } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      setMarking(false)
      toast.success(t('time.attendance.hr.saved'))
      await queryClient.invalidateQueries({ queryKey: ['attendance'] })
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const absent = canManage && day.status === 'MISSING_PUNCH'
  if (!absent && !day.canDecideReward) return null
  return (
    <div className="flex flex-col gap-2 pt-1">
      <div className="flex flex-wrap gap-2">
        {absent && !marking && (
          <Button size="sm" variant="outline" onClick={() => setMarking(true)}>
            {t('time.attendance.hr.markAbsent')}
          </Button>
        )}
        {day.canDecideReward && (
          <>
            <Button size="sm" disabled={act.isPending} onClick={() => act.mutate(true)}>
              {t('time.attendance.hr.approveDayOff')}
            </Button>
            <Button size="sm" variant="outline" disabled={act.isPending} onClick={() => act.mutate(false)}>
              {t('time.attendance.hr.rejectDayOff')}
            </Button>
          </>
        )}
      </div>
      {absent && marking && (
        <div className="flex flex-col gap-2">
          <Field label={t('time.attendance.hr.absentReason')} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
          <div className="flex gap-2">
            <Button size="sm" disabled={act.isPending || reason.trim().length < 5} onClick={() => act.mutate(null)}>
              {t('time.attendance.hr.markAbsent')}
            </Button>
            <Button size="sm" variant="outline" onClick={() => setMarking(false)}>
              {t('setup.cancel')}
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
