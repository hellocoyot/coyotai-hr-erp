import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarDays, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { useJobChoices } from '../employee/useJobChoices'
import { CalendarBranches } from './CalendarBranches'
import { CalendarForm, type CalendarMode } from './CalendarForm'
import { HolidaysSheet } from './HolidaysSheet'
import type { CalendarView } from './holidayValues'
import { EmptyState } from '../../components/EmptyState'

type Open = { kind: 'form'; mode: CalendarMode } | { kind: 'holidays' | 'branches'; calendar: CalendarView }

/** Setup → Holidays: calendars with their holidays, and which branches follow which calendar each year. */
export function HolidaySetup() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const [open, setOpen] = useState<Open>()
  const list = useQuery({
    queryKey: ['holiday-calendars'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/holiday-calendars')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['holiday-calendars'] })
  const toggle = useMutation({
    mutationFn: async (p: { id: string; active: boolean }) => {
      const { error, response } = await api.PUT('/api/v1/holiday-calendars/{id}/active', { params: { path: { id: p.id } }, body: { active: p.active } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('time.holidays.saved')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const confirm = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.POST('/api/v1/holiday-calendars/{id}/confirm', { params: { path: { id } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('time.holidays.confirmed')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const copy = useMutation({
    mutationFn: async (c: CalendarView) => {
      const { data, error, response } = await api.POST('/api/v1/holiday-calendars/{id}/copy', { params: { path: { id: c.id } } })
      if (!data) throw new Error(errorCode(error) || String(response.status))
      return { data, year: c.year + 1 }
    },
    onSuccess: ({ data, year }) => toast.success(t('time.holidays.copied', { year }) + (data.skipped ? ` ${t('time.holidays.copiedSkipped', { count: data.skipped })}` : '')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const branchNames = new Map((choices.data?.branches ?? []).map((b) => [b.id, b.name]))
  const title = open?.kind === 'form' ? t(`time.holidays.dialog.${open.mode.kind}`) : open?.kind === 'holidays' ? t('time.holidays.holidaysOf', { name: open.calendar.name }) : open ? t('time.holidays.branchesOf', { name: open.calendar.name }) : ''
  return (
    <>
      <PageHeader
        title={t('setup.tabs.holidays')}
        description={t('time.holidays.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setOpen({ kind: 'form', mode: { kind: 'sample' } })}>
              {t('time.holidays.sample')}
            </Button>
            <Button onClick={() => setOpen({ kind: 'form', mode: { kind: 'add' } })}>
              <Plus aria-hidden />
              {t('time.holidays.add')}
            </Button>
          </div>
        }
      />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && list.data.length === 0 && <EmptyState icon={CalendarDays}>{t('time.holidays.none')}</EmptyState>}
      {list.isSuccess && list.data.length > 0 && (
        <ListCard label={t('setup.tabs.holidays')}>
          {list.data.map((c) => (
            <ListRow
              key={c.id}
              icon={CalendarDays}
              title={c.name}
              off={!c.active}
              badges={
                <>
                  <Badge variant="info">{c.year}</Badge>
                  {c.country && <Badge variant="outline">{c.country}</Badge>}
                  {c.sample && <Badge variant="warning">{t('time.holidays.sampleBadge')}</Badge>}
                  {!c.active && <Badge variant="outline">{t('setup.off')}</Badge>}
                </>
              }
              actions={
                <>
                  {c.sample && (
                    <Button size="sm" disabled={confirm.isPending} onClick={() => confirm.mutate(c.id)}>
                      {t('time.holidays.confirm')}
                    </Button>
                  )}
                  <Button size="sm" variant="outline" onClick={() => setOpen({ kind: 'holidays', calendar: c })}>
                    {t('time.holidays.holidays')}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setOpen({ kind: 'branches', calendar: c })}>
                    {t('time.holidays.branches')}
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setOpen({ kind: 'form', mode: { kind: 'edit', calendar: c } })}>
                    {t('setup.edit')}
                  </Button>
                  <Button size="sm" variant="ghost" disabled={copy.isPending} onClick={() => copy.mutate(c)}>
                    {t('time.holidays.copy', { year: c.year + 1 })}
                  </Button>
                  <Button size="sm" variant="ghost" className="text-muted-foreground" disabled={toggle.isPending} onClick={() => toggle.mutate({ id: c.id, active: !c.active })}>
                    {t(c.active ? 'setup.switchOff' : 'setup.switchOn')}
                  </Button>
                </>
              }
            >
              <p className="mt-0.5 text-muted-foreground">
                {t('time.holidays.summary', { count: c.holidayCount, limit: c.optionalLimit })}
                {' · '}
                {c.branchIds.length === 0 ? t('time.holidays.noBranchYet') : c.branchIds.map((id) => branchNames.get(id) ?? '').filter(Boolean).join(', ')}
              </p>
              {c.sample && <p className="mt-0.5">{t('time.holidays.sampleCheck')}</p>}
            </ListRow>
          ))}
        </ListCard>
      )}
      <Sheet open={!!open} onOpenChange={(next) => !next && setOpen(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{title}</SheetTitle>
          </SheetHeader>
          {open?.kind === 'form' && <CalendarForm key={open.mode.kind === 'edit' ? open.mode.calendar.id : open.mode.kind} mode={open.mode} close={() => setOpen(undefined)} />}
          {open?.kind === 'holidays' && <HolidaysSheet key={open.calendar.id} calendar={list.data?.find((c) => c.id === open.calendar.id) ?? open.calendar} />}
          {open?.kind === 'branches' && <CalendarBranches key={open.calendar.id} calendar={open.calendar} others={list.data ?? []} close={() => setOpen(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
