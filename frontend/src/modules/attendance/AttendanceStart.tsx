import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarCheck } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field } from '../../components/Form'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { Refused } from './refusal'

type Start = components['schemas']['AttendanceStartView']
type Preview = components['schemas']['AttendanceStartPreview']

/** "Attendance starts on": one date for each legal company. The days before it stay empty. */
export function AttendanceStart() {
  const { t } = useTranslation()
  const starts = useQuery({
    queryKey: ['attendance-starts'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/attendance/starts')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  if (starts.data?.length === 0) return null
  return (
    <SectionCard icon={CalendarCheck} title={t('time.attendance.start.title')} about={t('time.attendance.start.about')}>
      {starts.isPending && <Skeleton className="h-11 w-full" />}
      {starts.isError && <p role="alert">{t('error.unknown')}</p>}
      {starts.data?.map((start) => <StartForm key={`${start.legalEntityId} ${start.version}`} start={start} named={starts.data.length > 1} />)}
    </SectionCard>
  )
}

function StartForm({ start, named }: { start: Start; named: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const dateFormat = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const saved = start.startsOn ?? ''
  const [date, setDate] = useState(saved)
  const [preview, setPreview] = useState<Preview>()
  const [refused, setRefused] = useState<Error>()
  const startsOn = date || undefined
  const save = useMutation({
    mutationFn: async (agreed: boolean) => {
      if (!agreed) {
        const { data, error } = await api.GET('/api/v1/attendance/starts/preview', { params: { query: { legalEntityId: start.legalEntityId, startsOn } } })
        if (!data) throw new Refused(error)
        // Something changes for days that have gone by: say so first.
        if (data.emptiedDays > 0 || data.fills) return data
      }
      const { error, response } = await api.PUT('/api/v1/attendance/starts', { body: { legalEntityId: start.legalEntityId, startsOn, version: start.version } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async (first) => {
      setRefused(undefined)
      setPreview(first)
      if (first) return
      toast.success(t('time.attendance.start.saved'))
      await Promise.all([['attendance-starts'], ['attendance'], ['dashboard'], ['me'], ['punch']].map((queryKey) => queryClient.invalidateQueries({ queryKey })))
    },
    onError: (error) => {
      setPreview(undefined)
      setRefused(error)
    },
  })
  const choose = (value: string) => {
    setDate(value)
    setPreview(undefined)
    setRefused(undefined)
  }
  const items = refused instanceof Refused ? refused.items : []
  const locked = refused?.message === 'start.locked'
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-full sm:w-64">
          <Field label={named ? start.legalEntityName : t('time.attendance.start.date')} type="date" value={date} onChange={(e) => choose(e.target.value)} />
        </div>
        {!preview && (
          <Button size="lg" disabled={date === saved || save.isPending} onClick={() => save.mutate(false)}>
            {t('time.attendance.start.save')}
          </Button>
        )}
      </div>
      {preview && (
        <div role="alert" className="flex flex-col gap-3 rounded-lg bg-warning-soft px-3.5 py-3 text-sm text-warning">
          <p>
            {preview.emptiedDays > 0
              ? t('time.attendance.start.empties', { days: preview.emptiedDays, people: preview.emptiedPeople })
              : date
                ? t('time.attendance.start.fills', { from: formatDate(date, dateFormat) })
                : t('time.attendance.start.removed', { date: formatDate(saved, dateFormat) })}
          </p>
          <div className="flex flex-wrap gap-2">
            <Button size="lg" disabled={save.isPending} onClick={() => save.mutate(true)}>
              {t('time.attendance.start.agree')}
            </Button>
            <Button size="lg" variant="outline" onClick={() => choose(saved)}>
              {t('setup.cancel')}
            </Button>
          </div>
        </div>
      )}
      {refused && (
        <div role="alert" className="rounded-lg bg-danger-soft px-3.5 py-3 text-sm text-danger">
          {t(`error.${refused.message}`, t('error.unknown'))}
          {items.map((item) => (
            <span key={item} className="block">
              {locked ? new Date(`${item}T00:00:00`).toLocaleDateString(undefined, { month: 'long', year: 'numeric' }) : item}
            </span>
          ))}
        </div>
      )}
    </div>
  )
}
