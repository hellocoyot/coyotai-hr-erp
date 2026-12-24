import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { RecordForm } from './RecordForm'
import type { Kind, PersonRecordView } from './recordValues'

type Editing = { kind: Kind; entry?: PersonRecordView }

/** Disciplinary and performance entries: two lists, each with an Add entry button. Entries are withdrawn, never deleted. */
export function RecordsTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState<Editing>()
  const records = useQuery({
    queryKey: ['employees', employeeId, 'records'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/records', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  if (records.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-32 w-full" />
        <Skeleton className="h-32 w-full" />
      </div>
    )
  }
  if (records.isError) return <p role="alert">{t('error.unknown')}</p>
  return (
    <div className="flex flex-col gap-5">
      {(['DISCIPLINARY', 'PERFORMANCE'] as const).map((kind) => (
        <RecordList
          key={kind}
          employeeId={employeeId}
          kind={kind}
          entries={records.data.filter((r) => r.kind === kind)}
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
      const { response } = await api.POST('/api/v1/employees/{id}/records/{recordId}/withdraw', {
        params: { path: { id: props.employeeId, recordId } },
      })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => toast.success(t('employees.records.withdrawn')),
    onError: () => toast.error(t('error.unknown')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['employees', props.employeeId, 'records'] }),
  })
  return (
    <Card className="gap-3 p-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{t(`employees.records.sections.${props.kind}`)}</h2>
          <p className="text-sm text-muted-foreground">{t(`employees.records.about.${props.kind}`)}</p>
        </div>
        <Button onClick={props.onAdd}>
          <Plus />
          {t('employees.records.add')}
        </Button>
      </div>
      {props.entries.length === 0 ? (
        <p className="text-sm text-muted-foreground">{t('employees.records.empty')}</p>
      ) : (
        <ul className="flex flex-col gap-4">
          {props.entries.map((r) => (
            <li key={r.id} className={`flex flex-col gap-1 border-s-2 ps-4 ${r.active ? 'border-primary/30' : 'border-muted opacity-60'}`}>
              <p className="text-sm text-muted-foreground">
                {formatDate(r.date, dateFormat)}
                {r.reviewPeriod && ` · ${r.reviewPeriod}`}
                {r.rating && ` · ${t(`employees.records.ratings.${r.rating}`)}`}
              </p>
              <p className="font-medium break-words">
                {r.title}
                {!r.active && <span className="ms-2 text-sm font-normal text-muted-foreground">{t('employees.records.withdrawnTag')}</span>}
              </p>
              {r.details && <p className="text-sm break-words whitespace-pre-line">{r.details}</p>}
              {r.enteredBy && <p className="text-sm text-muted-foreground">{t('employees.records.enteredBy', { who: r.enteredBy })}</p>}
              {!r.active && r.withdrawnBy && (
                <p className="text-sm text-muted-foreground">
                  {t('employees.records.withdrawnBy', { who: r.withdrawnBy, date: r.withdrawnAt ? formatDate(new Date(r.withdrawnAt), dateFormat) : '' })}
                </p>
              )}
              {r.active && (
                <div className="flex flex-wrap gap-2 pt-1">
                  <Button variant="outline" size="sm" onClick={() => props.onChange(r)}>
                    {t('employees.records.change')}
                  </Button>
                  <Button variant="ghost" size="sm" disabled={withdraw.isPending} onClick={() => withdraw.mutate(r.id)}>
                    {t('employees.records.withdraw')}
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  )
}
