import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Field } from '../../components/Form'
import type { DayView } from './attendanceValues'

type Decision = 'absent' | 'approve' | 'reject'

/**
 * What HR can do on one day of the list: mark a missing punch Absent with a reason, or decide the overtime or the work on
 * a day off of someone who has no sign-in (everyone else's goes to their manager as a request).
 */
export function DayActions({ day, canManage }: { day: DayView; canManage: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [asking, setAsking] = useState(false)
  const [reason, setReason] = useState('')
  const who = { employeeId: day.employeeId, date: day.date }
  const act = useMutation({
    mutationFn: async (decision: Decision) => {
      const { error, response } =
        decision === 'absent'
          ? await api.POST('/api/v1/attendance/days/absent', { body: { ...who, reason: reason.trim() } })
          : await api.POST(day.dayOffForHr ? '/api/v1/attendance/days/day-off' : '/api/v1/attendance/days/overtime', {
              body: { ...who, approve: decision === 'approve', reason: decision === 'reject' ? reason.trim() : undefined },
            })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      setAsking(false)
      toast.success(t('time.attendance.hr.saved'))
      await queryClient.invalidateQueries({ queryKey: ['attendance'] })
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const absent = day.status === 'MISSING_PUNCH'
  if (!canManage || (!absent && !day.overtimeForHr && !day.dayOffForHr)) return null
  const kind = day.dayOffForHr ? 'dayOff' : 'overtime'
  const refuse = t(absent ? 'time.attendance.hr.markAbsent' : 'time.attendance.hr.decide.reject')
  return (
    <div className="flex flex-col gap-2 pt-1">
      {!absent && <p className="text-sm text-muted-foreground">{t(`time.attendance.hr.decide.about.${kind}`)}</p>}
      {!asking && (
        <div className="flex flex-wrap gap-2">
          {!absent && (
            <Button size="sm" disabled={act.isPending} onClick={() => act.mutate('approve')}>
              {t(`time.attendance.hr.decide.approve.${kind}`)}
            </Button>
          )}
          <Button size="sm" variant="outline" disabled={act.isPending} onClick={() => setAsking(true)}>
            {refuse}
          </Button>
        </div>
      )}
      {asking && (
        <div className="flex flex-col gap-2">
          <Field
            label={t(absent ? 'time.attendance.hr.absentReason' : 'time.attendance.hr.decide.reason')}
            maxLength={500}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
          <div className="flex gap-2">
            <Button size="sm" disabled={act.isPending || reason.trim().length < 5} onClick={() => act.mutate(absent ? 'absent' : 'reject')}>
              {refuse}
            </Button>
            <Button size="sm" variant="outline" onClick={() => setAsking(false)}>
              {t('setup.cancel')}
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
