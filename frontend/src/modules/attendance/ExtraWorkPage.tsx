import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { AlarmClockPlus, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { type ExtraWorkKind, type ExtraWorkStatus, KINDS, refusal, STATUSES } from './extraWork'
import { Refused } from './refusal'
import { ExtraWorkDetail } from './ExtraWorkDetail'
import { ExtraWorkForm } from './ExtraWorkForm'
import { ExtraWorkLines } from './ExtraWorkLines'

const PAGE = 25

/** People → Extra work: what was asked of the people I reach, the latest first. Tap a line to open it. */
export function ExtraWorkPage() {
  const { t } = useTranslation()
  // The address says what is open, so a message can lead straight to it: ?open=<id>, or ?ask=1 for the form.
  const [params, setParams] = useSearchParams()
  const shown = params.get('open')
  const [filter, setFilter] = useState({ kind: '', status: '', from: '', to: '' })
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['attendance', 'extra-work', filter, page],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/attendance/extra-work', {
        params: {
          query: {
            kind: (filter.kind || undefined) as ExtraWorkKind | undefined,
            status: (filter.status || undefined) as ExtraWorkStatus | undefined,
            from: filter.from || undefined,
            to: filter.to || undefined,
            page,
            size: PAGE,
          },
        },
      })
      if (!data) throw new Refused(error)
      return data
    },
  })
  const asking = params.has('ask') && !!list.data?.canAsk
  const set = (patch: Partial<typeof filter>) => {
    setFilter((f) => ({ ...f, ...patch }))
    setPage(0)
  }
  const close = () => setParams({}, { replace: true })
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('time.extra.title')}
        description={t('time.extra.about')}
        action={
          list.data?.canAsk && (
            <Button onClick={() => setParams({ ask: '1' })}>
              <Plus aria-hidden />
              {t('time.extra.ask')}
            </Button>
          )
        }
      />
      <Card className="grid grid-cols-2 items-start gap-3 p-4 sm:p-5 lg:grid-cols-4">
        <SelectField label={t('time.extra.what')} value={filter.kind} onChange={(e) => set({ kind: e.target.value })}>
          <option value="">{t('time.extra.allKinds')}</option>
          {KINDS.map((k) => (
            <option key={k} value={k}>
              {t(`time.extra.kind.${k}`)}
            </option>
          ))}
        </SelectField>
        <SelectField label={t('time.extra.statusLabel')} value={filter.status} onChange={(e) => set({ status: e.target.value })}>
          <option value="">{t('time.extra.allStatuses')}</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {t(`time.extra.status.${s}`)}
            </option>
          ))}
        </SelectField>
        <Field label={t('time.extra.fromDay')} type="date" value={filter.from} onChange={(e) => set({ from: e.target.value })} />
        <Field label={t('time.extra.toDay')} type="date" min={filter.from || undefined} value={filter.to} onChange={(e) => set({ to: e.target.value })} />
      </Card>
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{refusal(t, list.error, 'DAY_MONTH_YEAR')}</p>}
      {list.data?.items.length === 0 && <EmptyState icon={AlarmClockPlus}>{t('time.extra.none')}</EmptyState>}
      {!!list.data?.items.length && (
        <Card className="gap-0 overflow-hidden py-0">
          <p className="border-b px-4 py-3 text-sm font-medium sm:px-5">{t('time.extra.count', { count: list.data.total })}</p>
          <ExtraWorkLines named items={list.data.items} open={(id) => setParams({ open: id })} />
          <Pager page={page} pages={Math.ceil(list.data.total / PAGE)} onPage={setPage} />
        </Card>
      )}
      <Sheet open={asking || !!shown} onOpenChange={(open) => !open && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t(asking ? 'time.extra.ask' : 'time.extra.title')}</SheetTitle>
          </SheetHeader>
          {asking && list.data ? (
            <ExtraWorkForm extraShifts={list.data.extraShifts} shifts={list.data.shifts} close={close} done={close} />
          ) : (
            shown && <ExtraWorkDetail key={shown} id={shown} close={close} />
          )}
        </SheetContent>
      </Sheet>
    </div>
  )
}
