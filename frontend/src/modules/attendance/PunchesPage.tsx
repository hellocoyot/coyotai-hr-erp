import { useQuery } from '@tanstack/react-query'
import { Clock, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { type Column, DataTable } from '../../components/DataTable'
import { EmptyState } from '../../components/EmptyState'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { ExportButton } from '../dataio/ExportButton'
import { useCan } from '../tenancy/useCompanies'
import { PersonCell } from '../employee/PersonCell'
import { useJobChoices } from '../employee/useJobChoices'
import { PersonSearch } from '../employee/PersonSearch'
import { AddPunchForm, CancelPunchForm } from './PunchForms'
import { clockText, rangeOk, todayText, type PunchView } from './punchValues'

const PAGE = 25

/** People → Punches: the punches of a day or a few days, for the people my role (or my team) reaches. */
export function PunchesPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const timeFormat = settings.data?.timeFormat ?? 'H24'
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const canManage = useCan('attendance.manage')
  const choices = useJobChoices()
  const [from, setFrom] = useState(todayText)
  const [to, setTo] = useState(todayText)
  const [branch, setBranch] = useState('')
  const [department, setDepartment] = useState('')
  const [person, setPerson] = useState({ id: '', label: '' })
  const [page, setPage] = useState(0)
  const [adding, setAdding] = useState(false)
  const [cancelling, setCancelling] = useState<PunchView>()
  const valid = rangeOk(from, to)
  const list = useQuery({
    queryKey: ['punches', from, to, branch, department, person.id, page],
    enabled: valid,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/punches', {
        params: { query: { from, to, branchId: branch || undefined, departmentId: department || undefined, employeeId: person.id || undefined, page, size: PAGE } },
      })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const reset = <T,>(set: (value: T) => void) => (value: T) => {
    set(value)
    setPage(0)
  }
  const total = list.data?.total ?? 0
  const mayCancel = !!list.data?.canManage
  const columns: Column<PunchView>[] = [
    { key: 'person', head: t('time.punch.hr.person'), main: true, cell: (p) => <PersonCell id={p.employeeId} name={p.employeeName} number={p.employeeNumber} /> },
    {
      key: 'kind',
      head: t('time.punch.hr.kind'),
      cell: (p) => (
        <div className="flex flex-wrap gap-1.5">
          <Badge variant={p.kind === 'IN' ? 'success' : 'info'}>{t(`time.punch.kind.${p.kind}`)}</Badge>
          {p.cancelled && <Badge variant="outline">{t('time.punch.cancelled')}</Badge>}
        </div>
      ),
    },
    {
      key: 'when',
      head: t('time.punch.hr.when'),
      cell: (p) => (
        <div className={`whitespace-nowrap ${p.cancelled ? 'line-through' : ''}`}>
          <p className="font-semibold">{clockText(p.punchedAt, p.timeZone, timeFormat)}</p>
          <p className="text-muted-foreground">{formatDate(p.businessDate, dateFormat)}</p>
        </div>
      ),
    },
    {
      key: 'where',
      head: t('time.punch.hr.where'),
      full: true,
      cell: (p) => (
        <div className="break-words">
          <p>
            {t(`time.punch.source.${p.source}`)} · {p.branchName}
            {p.distanceMetres != null && ` · ${t('time.punch.distance', { metres: p.distanceMetres })}`}
            {p.accuracyMetres != null && ` · ${t('time.punch.accuracy', { metres: Math.round(p.accuracyMetres) })}`}
          </p>
          {p.reason && <p className="text-muted-foreground">{t('time.punch.addedBecause', { reason: p.reason })}</p>}
          {p.cancelReason && <p className="text-muted-foreground">{t('time.punch.cancelledBecause', { reason: p.cancelReason })}</p>}
        </div>
      ),
    },
    ...(mayCancel
      ? [
          {
            key: 'cancel',
            head: t('time.punch.hr.action'),
            full: true,
            number: true,
            cell: (p: PunchView) =>
              p.cancelled ? null : (
                <Button size="sm" variant="outline" onClick={() => setCancelling(p)}>
                  {t('time.punch.hr.cancel')}
                </Button>
              ),
          },
        ]
      : []),
  ]
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('time.punch.hr.title')}
        description={t('time.punch.hr.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <ExportButton report="punches" permission="attendance.view" filters={{ from, to, branch, department, employee: person.id }} />
            {canManage && (
              <Button onClick={() => setAdding(true)}>
                <Plus aria-hidden />
                {t('time.punch.hr.add')}
              </Button>
            )}
          </div>
        }
      />
      <Card className="grid items-start gap-3 p-4 sm:p-5 xl:grid-cols-[4fr_5fr_4fr]">
        <div className="grid grid-cols-2 gap-3 max-[22rem]:grid-cols-1">
          <Field label={t('time.punch.hr.from')} type="date" value={from} onChange={(e) => { reset(setFrom)(e.target.value) }} />
          <Field label={t('time.punch.hr.to')} type="date" value={to} onChange={(e) => { reset(setTo)(e.target.value) }} />
        </div>
        {!valid && <p role="alert" className="text-sm text-destructive xl:order-last xl:col-span-3">{t('time.punch.hr.rangeHint')}</p>}
        {choices.isSuccess && (
          <div className="grid gap-3 sm:grid-cols-2">
            <SelectField label={t('time.punch.hr.branch')} value={branch} onChange={(e) => reset(setBranch)(e.target.value)}>
              <option value="">{t('time.punch.hr.allBranches')}</option>
              {choices.data.branches.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </SelectField>
            <SelectField label={t('time.punch.hr.department')} value={department} onChange={(e) => reset(setDepartment)(e.target.value)}>
              <option value="">{t('time.punch.hr.allDepartments')}</option>
              {choices.data.departments.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))}
            </SelectField>
          </div>
        )}
        <PersonSearch
          label={t('time.punch.hr.person')}
          value={person.id}
          valueLabel={person.label}
          emptyLabel={t('time.punch.hr.everyone')}
          onChange={(id, label) => {
            setPerson({ id, label })
            setPage(0)
          }}
        />
      </Card>
      {list.isFetching && !list.data && valid && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.data && list.data.items.length === 0 && <EmptyState icon={Clock}>{t('time.punch.hr.none')}</EmptyState>}
      {list.data && list.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <p className="border-b px-4 py-3 text-sm font-medium sm:px-5">{t('time.punch.hr.count', { count: total })}</p>
          <DataTable label={t('time.punch.hr.title')} columns={columns} rows={list.data.items} rowKey={(p) => p.id} muted={(p) => p.cancelled} />
          <Pager page={page} pages={Math.ceil(total / PAGE)} onPage={setPage} />
        </Card>
      )}
      <Sheet open={adding} onOpenChange={setAdding}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.punch.hr.addTitle')}</SheetTitle>
          </SheetHeader>
          {adding && <AddPunchForm day={to} close={() => setAdding(false)} />}
        </SheetContent>
      </Sheet>
      <Sheet open={!!cancelling} onOpenChange={(open) => !open && setCancelling(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.punch.hr.cancelTitle')}</SheetTitle>
          </SheetHeader>
          {cancelling && <CancelPunchForm punch={cancelling} close={() => setCancelling(undefined)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}
