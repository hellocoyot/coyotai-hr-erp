import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { TextareaField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { DocumentForm, type DocumentMode } from './DocumentForm'
import { type DocumentView, expiryState } from './documentValues'
import { today } from './employeeValues'

const fileUrl = (employeeId: string, documentId: string, older?: string) =>
  `/api/v1/employees/${employeeId}/documents/${documentId}/file${older ? `?older=${older}` : ''}`

/** The employee's documents, grouped by kind, with what is still missing at the top. */
export function DocumentsTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const [mode, setMode] = useState<DocumentMode>()
  const documents = useQuery({
    queryKey: ['employees', employeeId, 'documents'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/documents', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  if (documents.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-24 w-full" />
        <Skeleton className="h-24 w-full" />
      </div>
    )
  }
  if (documents.isError) return <p role="alert">{t('error.unknown')}</p>
  const { canManage, canVerify, missing } = documents.data
  const groups = new Map<string, { typeName: string; items: DocumentView[] }>()
  for (const d of documents.data.documents) {
    const group = groups.get(d.typeId) ?? { typeName: d.typeName, items: [] }
    group.items.push(d)
    groups.set(d.typeId, group)
  }
  const title = mode
    ? t(`employees.docs.dialog.${mode.kind}`, { name })
    : ''
  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t('employees.docs.about')}</p>
        {canManage && (
          <Button onClick={() => setMode({ kind: 'add' })}>
            <Plus />
            {t('employees.docs.add')}
          </Button>
        )}
      </div>
      {missing.length > 0 && (
        <Card className="gap-1 border-amber-300 bg-amber-50 p-4 dark:bg-amber-950/20" data-testid="missing-documents">
          <p className="font-medium">{t('employees.docs.missing')}</p>
          <p className="text-sm">{missing.map((m) => m.typeName).join(', ')}</p>
        </Card>
      )}
      {groups.size === 0 ? (
        <p className="text-sm text-muted-foreground">{t('employees.docs.empty')}</p>
      ) : (
        [...groups.entries()].map(([typeId, group]) => (
          <Card key={typeId} className="gap-3 p-5">
            <h2 className="font-semibold">{group.typeName}</h2>
            <ul className="flex flex-col gap-4">
              {group.items.map((d) => (
                <DocumentRow key={d.id} employeeId={employeeId} document={d} canManage={canManage} canVerify={canVerify} onMode={setMode} />
              ))}
            </ul>
          </Card>
        ))
      )}
      <Sheet open={!!mode} onOpenChange={(open) => !open && setMode(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{title}</SheetTitle>
          </SheetHeader>
          {mode && <DocumentForm key={`${mode.kind}-${'document' in mode ? mode.document.id : ''}`} employeeId={employeeId} mode={mode} close={() => setMode(undefined)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function DocumentRow(props: { employeeId: string; document: DocumentView; canManage: boolean; canVerify: boolean; onMode: (mode: DocumentMode) => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const d = props.document
  const [rejecting, setRejecting] = useState(false)
  const [reason, setReason] = useState('')
  const expiry = expiryState(d.expiryDate, today())
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['employees', props.employeeId, 'documents'] }).then(() => queryClient.invalidateQueries({ queryKey: ['pending-documents'] }))
  const act = useMutation({
    mutationFn: async (action: 'verify' | 'withdraw' | 'reject') => {
      const path = { id: props.employeeId, documentId: d.id }
      const result =
        action === 'reject'
          ? await api.POST('/api/v1/employees/{id}/documents/{documentId}/reject', { params: { path }, body: { reason: reason.trim() } })
          : await api.POST(`/api/v1/employees/{id}/documents/{documentId}/${action}`, { params: { path } })
      if (!result.response.ok) throw new Error(errorCode(result.error))
      return action
    },
    onSuccess: (action) => {
      toast.success(t(`employees.docs.done.${action}`))
      setRejecting(false)
      setReason('')
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const date = (value?: string) => (value ? formatDate(value, dateFormat) : '')
  return (
    <li className={`flex flex-col gap-1 border-s-2 ps-4 ${d.active ? 'border-primary/30' : 'border-muted opacity-60'}`}>
      <div className="flex flex-wrap items-center gap-2">
        <a className="font-medium break-all underline-offset-2 hover:underline" href={fileUrl(props.employeeId, d.id)} download>
          {d.title || d.fileName}
        </a>
        {d.active && <Badge variant={d.status === 'VERIFIED' ? 'default' : d.status === 'REJECTED' ? 'destructive' : 'secondary'}>{t(`employees.docs.status.${d.status}`)}</Badge>}
        {!d.active && <Badge variant="outline">{t('employees.docs.withdrawnTag')}</Badge>}
        {d.confidential && <Badge variant="outline">{t('employees.docs.confidential')}</Badge>}
        {d.active && expiry.kind === 'expired' && <Badge variant="destructive">{t('employees.docs.expired', { count: expiry.days })}</Badge>}
        {d.active && expiry.kind === 'today' && <Badge variant="destructive">{t('employees.docs.expiresToday')}</Badge>}
        {d.active && expiry.kind === 'soon' && <Badge className="bg-amber-500 text-white hover:bg-amber-500">{t('employees.docs.expiresSoon', { count: expiry.days })}</Badge>}
      </div>
      <p className="text-sm text-muted-foreground">
        {[d.title ? d.fileName : '', d.issueDate && t('employees.docs.issued', { date: date(d.issueDate) }), d.expiryDate && t('employees.docs.expires', { date: date(d.expiryDate) })].filter(Boolean).join(' · ')}
      </p>
      {d.remark && <p className="text-sm break-words whitespace-pre-line">{d.remark}</p>}
      {d.status === 'REJECTED' && d.statusReason && <p className="text-sm text-destructive break-words">{t('employees.docs.rejectedBecause', { reason: d.statusReason })}</p>}
      <p className="text-sm text-muted-foreground">
        {t('employees.docs.uploaded', { who: d.uploadedBy ?? '', date: date(d.uploadedAt.slice(0, 10)) })}
        {d.status === 'VERIFIED' && d.statusBy && ` · ${t('employees.docs.verifiedBy', { who: d.statusBy })}`}
      </p>
      {d.olderFiles.length > 0 && (
        <details className="text-sm">
          <summary className="cursor-pointer text-muted-foreground">{t('employees.docs.older', { count: d.olderFiles.length })}</summary>
          <ul className="mt-1 flex flex-col gap-1 ps-2">
            {d.olderFiles.map((f) => (
              <li key={f.id}>
                <a className="underline-offset-2 hover:underline" href={fileUrl(props.employeeId, d.id, f.id)} download>
                  {f.fileName}
                </a>{' '}
                <span className="text-muted-foreground">{t('employees.docs.replacedOn', { date: date(f.replacedAt.slice(0, 10)) })}</span>
              </li>
            ))}
          </ul>
        </details>
      )}
      {d.active && (props.canManage || props.canVerify) && (
        <div className="flex flex-wrap gap-2 pt-1">
          {props.canVerify && d.status === 'PENDING' && (
            <>
              <Button size="sm" disabled={act.isPending} onClick={() => act.mutate('verify')}>
                {t('employees.docs.verify')}
              </Button>
              <Button size="sm" variant="outline" disabled={act.isPending} onClick={() => setRejecting(true)}>
                {t('employees.docs.reject')}
              </Button>
            </>
          )}
          {props.canManage && (
            <>
              <Button size="sm" variant="outline" onClick={() => props.onMode({ kind: 'replace', document: d })}>
                {t('employees.docs.replace')}
              </Button>
              <Button size="sm" variant="outline" onClick={() => props.onMode({ kind: 'edit', document: d })}>
                {t('employees.docs.change')}
              </Button>
              <Button size="sm" variant="ghost" disabled={act.isPending} onClick={() => act.mutate('withdraw')}>
                {t('employees.docs.withdraw')}
              </Button>
            </>
          )}
        </div>
      )}
      {rejecting && (
        <div className="flex flex-col gap-2 pt-2">
          <TextareaField label={t('employees.docs.reason')} maxLength={300} value={reason} onChange={(event) => setReason(event.target.value)} />
          <div className="flex gap-2">
            <Button size="sm" variant="destructive" disabled={!reason.trim() || act.isPending} onClick={() => act.mutate('reject')}>
              {t('employees.docs.reject')}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setRejecting(false)}>
              {t('setup.cancel')}
            </Button>
          </div>
        </div>
      )}
    </li>
  )
}
