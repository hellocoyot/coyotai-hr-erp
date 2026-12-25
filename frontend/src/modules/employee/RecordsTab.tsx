import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Lock, type LucideIcon, Plus, ShieldAlert, Star } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { RecordForm } from './RecordForm'
import type { Kind, PersonRecordView } from './recordValues'

type Editing = { kind: Kind; entry?: PersonRecordView }

const ICONS: Record<Kind, LucideIcon> = { DISCIPLINARY: ShieldAlert, PERFORMANCE: Star }

/**
 * Disciplinary and performance entries: two lists, each with an Add entry button. Entries are withdrawn, never
 * deleted. `hidden`: these are records about the signed-in person themself, which someone else must look after.
 */
export function RecordsTab({ employeeId, name, hidden }: { employeeId: string; name: string; hidden: boolean }) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState<Editing>()
  const records = useQuery({
    queryKey: ['employees', employeeId, 'records'],
    enabled: !hidden,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/records', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  if (hidden) return <EmptyState icon={Lock}>{t('employees.records.own')}</EmptyState>
  if (records.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-32 w-full" />
        <Skeleton className="h-32 w-full" />
      </div>
    )
  }
  if (records.isError) {
    if (records.error.message === '403') return <EmptyState icon={Lock}>{t('employees.records.noAccess')}</EmptyState>
    return (
      <div role="alert" className="flex flex-col items-start gap-3">
        <p>{t('employees.records.failed')}</p>
        <Button variant="outline" onClick={() => void records.refetch()}>
          {t('employees.records.tryAgain')}
        </Button>
      </div>
    )
  }
  // The server sends the latest first; withdrawn entries go to the end.
  return (
    <div className="grid items-start gap-5 xl:grid-cols-2">
      {(['DISCIPLINARY', 'PERFORMANCE'] as const).map((kind) => (
        <RecordList
          key={kind}
          employeeId={employeeId}
          kind={kind}
          entries={records.data.filter((r) => r.kind === kind).sort((a, b) => Number(b.active) - Number(a.active))}
          onAdd={() => setEditing({ kind })}
          onChange={(entry) => setEditing({ kind, entry })}
        />
      ))}
      <Sheet open={!!editing} onOpenChange={(open) => !open && setEditing(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{editing ? t(`employees.records.${editing.entry ? 'changeTitle' : 'addTitle'}.${editing.kind}`, { name }) : ''}</SheetTitle>
          </SheetHeader>
          {editing && <RecordForm employeeId={employeeId} kind={editing.kind} entry={editing.entry} close={() => setEditing(undefined)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function RecordList(props: {
  employeeId: string
  kind: Kind
  entries: PersonRecordView[]
  onAdd: () => void
  onChange: (entry: PersonRecordView) => void
}) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const queryClient = useQueryClient()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const withdraw = useMutation({
    mutationFn: async (recordId: string) => {
      const { error, response } = await api.POST('/api/v1/employees/{id}/records/{recordId}/withdraw', {
        params: { path: { id: props.employeeId, recordId } },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.records.withdrawn')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['employees', props.employeeId, 'records'] }),
  })
  return (
    <SectionCard
      icon={ICONS[props.kind]}
      title={t(`employees.records.sections.${props.kind}`)}
      about={t(`employees.records.about.${props.kind}`)}
      padded={false}
      action={
        <Button aria-label={t(`employees.records.addNamed.${props.kind}`)} onClick={props.onAdd}>
          <Plus aria-hidden />
          {t('employees.records.add')}
        </Button>
      }
    >
      {props.entries.length === 0 ? (
        <p className="px-5 py-8 text-center text-sm text-pretty text-muted-foreground">{t(`employees.records.empty.${props.kind}`)}</p>
      ) : (
        <ul className="divide-y">
          {props.entries.map((r) => (
            <li key={r.id} className="flex flex-col gap-1 px-4 py-4 text-sm sm:px-5">
              <div className={r.active ? '' : 'opacity-65'}>
                <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-muted-foreground">
                  <span className="font-medium">{formatDate(r.date, dateFormat)}</span>
                  {r.reviewPeriod && <span className="break-words">· {r.reviewPeriod}</span>}
                </p>
                <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-1">
                  <h3 className="min-w-0 text-base leading-snug font-semibold break-words">{r.title}</h3>
                  {r.rating && <Badge variant={r.rating === 'NEEDS_IMPROVEMENT' ? 'warning' : 'success'}>{t(`employees.records.ratings.${r.rating}`)}</Badge>}
                  {!r.active && <Badge variant="outline">{t('employees.records.withdrawnTag')}</Badge>}
                </div>
                {r.details && <p className="mt-1 break-words whitespace-pre-line">{r.details}</p>}
                {r.enteredBy && <p className="mt-1 text-muted-foreground">{t('employees.records.enteredBy', { who: r.enteredBy })}</p>}
                {!r.active && r.withdrawnBy && (
                  <p className="text-muted-foreground">
                    {t('employees.records.withdrawnBy', { who: r.withdrawnBy, date: r.withdrawnAt ? formatDate(new Date(r.withdrawnAt), dateFormat) : '' })}
                  </p>
                )}
              </div>
              {r.active && (
                <div className="flex flex-wrap gap-2 pt-1.5">
                  <Button variant="outline" size="sm" onClick={() => props.onChange(r)}>
                    {t('employees.records.change')}
                  </Button>
                  <Button variant="ghost" size="sm" className="text-muted-foreground" disabled={withdraw.isPending} onClick={() => withdraw.mutate(r.id)}>
                    {t('employees.records.withdraw')}
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </SectionCard>
  )
}
