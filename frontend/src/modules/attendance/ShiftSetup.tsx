import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock, MapPin, Moon, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { controlClass, Field } from '../../components/Form'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import { useJobChoices } from '../employee/useJobChoices'
import { ShiftForm, type ShiftMode } from './ShiftForm'
import { describeShift, hoursText } from './shiftValues'
import { useShifts } from './useShifts'
import { cn } from 'cn'
import { EmptyState } from '../../components/EmptyState'

/** Setup → Shifts: the company's shifts, and the default shift of each branch. */
export function ShiftSetup() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const shifts = useShifts()
  const [mode, setMode] = useState<ShiftMode>()
  const defaults = useQuery({
    queryKey: ['shifts', 'branch-defaults'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/shifts/branch-defaults')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const toggle = useMutation({
    mutationFn: async (p: { id: string; active: boolean }) => {
      const { error, response } = await api.PUT('/api/v1/shifts/{id}/active', { params: { path: { id: p.id } }, body: { active: p.active } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('time.shifts.saved')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['shifts'] }),
  })
  const [countsFrom, setCountsFrom] = useState('')
  const setDefault = useMutation({
    mutationFn: async (p: { branchId: string; shiftId: string }) => {
      const { error, response } = await api.PUT('/api/v1/shifts/branch-defaults/{locationId}', { params: { path: { locationId: p.branchId } }, body: { shiftId: p.shiftId || undefined, validFrom: countsFrom || undefined } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('time.shifts.saved')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['shifts', 'branch-defaults'] }),
  })
  const active = (shifts.data ?? []).filter((s) => s.active)
  const defaultOf = (branchId: string) => (defaults.data ?? []).find((d) => d.locationId === branchId)?.shiftId ?? ''
  return (
    <>
      <PageHeader
        title={t('setup.tabs.shifts')}
        description={t('time.shifts.about')}
        action={
          <Button onClick={() => setMode({ kind: 'add' })}>
            <Plus aria-hidden />
            {t('time.shifts.add')}
          </Button>
        }
      />
      {shifts.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {shifts.isError && <p role="alert">{t('error.unknown')}</p>}
      {shifts.isSuccess && shifts.data.length === 0 && <EmptyState icon={Clock}>{t('time.shifts.none')}</EmptyState>}
      {shifts.isSuccess && shifts.data.length > 0 && (
        <ListCard label={t('setup.tabs.shifts')}>
          {shifts.data.map((s) => (
            <ListRow
              key={s.id}
              icon={s.crossesMidnight ? Moon : Clock}
              title={s.name}
              off={!s.active}
              badges={
                <>
                  <Badge variant="secondary">{s.code}</Badge>
                  {s.flexible && <Badge variant="outline">{t('time.shifts.flexibleBadge')}</Badge>}
                  {!s.active && <Badge variant="outline">{t('setup.off')}</Badge>}
                </>
              }
              actions={
                <>
                  <Button size="sm" variant="outline" onClick={() => setMode({ kind: 'edit', shift: s })}>
                    {t('setup.edit')}
                  </Button>
                  <Button size="sm" variant="ghost" className="text-muted-foreground" disabled={toggle.isPending} onClick={() => toggle.mutate({ id: s.id, active: !s.active })}>
                    {t(s.active ? 'setup.switchOff' : 'setup.switchOn')}
                  </Button>
                </>
              }
            >
              <p className="mt-0.5 font-medium tabular-nums">{describeShift(t, s)}</p>
              <p className="text-muted-foreground">
                {t('time.shifts.summary', { full: hoursText(s.fullDayMinutes), half: hoursText(s.halfDayMinutes), rest: s.breakMinutes })}
                {!s.flexible && ` · ${t('time.shifts.graceSummary', { late: s.lateGraceMinutes, early: s.earlyGraceMinutes })}`}
              </p>
            </ListRow>
          ))}
        </ListCard>
      )}
      {shifts.isSuccess && (choices.data?.branches.length ?? 0) > 0 && (
        <SectionCard icon={MapPin} title={t('time.shifts.defaultTitle')} about={t('time.shifts.defaultAbout')} padded={false}>
          <div className="grid items-end gap-x-4 gap-y-1.5 border-b bg-muted/60 p-4 sm:grid-cols-[14rem_1fr] sm:px-5">
            <Field label={t('time.countsFrom')} type="date" value={countsFrom} onChange={(e) => setCountsFrom(e.target.value)} />
            <p className="text-sm text-muted-foreground sm:pb-2.5">{t('time.countsFromHint')}</p>
          </div>
          <ul className="divide-y">
            {(choices.data?.branches ?? []).filter((b) => b.active).map((b) => (
              <li key={b.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1.5 px-4 py-3 sm:px-5">
                <label htmlFor={`default-${b.id}`} className="text-sm font-medium">
                  {b.name}
                </label>
                <select
                  id={`default-${b.id}`}
                  className={cn(controlClass, 'w-full sm:w-80')}
                  disabled={setDefault.isPending}
                  value={defaultOf(b.id)}
                  onChange={(e) => setDefault.mutate({ branchId: b.id, shiftId: e.target.value })}
                >
                  <option value="">{t('time.shifts.noDefault')}</option>
                  {active.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name} ({describeShift(t, s)})
                    </option>
                  ))}
                  {/* A switched-off default stays visible until it is replaced. */}
                  {!active.some((s) => s.id === defaultOf(b.id)) && defaultOf(b.id) && <option value={defaultOf(b.id)}>{shifts.data.find((s) => s.id === defaultOf(b.id))?.name}</option>}
                </select>
              </li>
            ))}
          </ul>
        </SectionCard>
      )}
      <Sheet open={!!mode} onOpenChange={(open) => !open && setMode(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{mode ? t(`time.shifts.dialog.${mode.kind}`) : ''}</SheetTitle>
          </SheetHeader>
          {mode && <ShiftForm key={mode.kind === 'edit' ? mode.shift.id : 'add'} mode={mode} close={() => setMode(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
