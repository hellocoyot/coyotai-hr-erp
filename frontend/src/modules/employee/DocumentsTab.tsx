import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronDown, Download, FileText, FolderOpen, Lock, Plus, TriangleAlert } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { TextareaField } from '../../components/Form'
import { ListRow } from '../../components/ListCard'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { DocumentForm, type DocumentMode } from './DocumentForm'
import { type DocumentView, expiryState } from './documentValues'
import { today } from './employeeValues'

const fileUrl = (employeeId: string, documentId: string, older?: string) =>
  `/api/v1/employees/${employeeId}/documents/${documentId}/file${older ? `?older=${older}` : ''}`

/** The employee's documents, in one list with the latest on top, and what is still missing above it. */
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
  // One list, the latest on top; withdrawn documents go to the end.
  const rows = [...documents.data.documents].sort((a, b) => Number(b.active) - Number(a.active) || Date.parse(b.uploadedAt) - Date.parse(a.uploadedAt))
  const title = mode
    ? t(`employees.docs.dialog.${mode.kind}`, { name })
    : ''
  return (
    <div className="flex flex-col gap-5">
      {missing.length > 0 && (
        <div className="flex items-start gap-3 rounded-xl border border-warning/25 bg-warning-soft px-4 py-3.5 text-warning sm:px-5" data-testid="missing-documents">
          <TriangleAlert aria-hidden className="mt-0.5 size-5 shrink-0" />
          <div className="min-w-0">
            <p className="font-semibold">{t('employees.docs.missing')}</p>
            <p className="text-sm break-words">{missing.map((m) => m.typeName).join(', ')}</p>
          </div>
        </div>
      )}
      <SectionCard
        icon={FolderOpen}
        title={t('employees.docs.listTitle')}
        about={t('employees.docs.about')}
        padded={false}
        action={
          canManage && (
            <Button onClick={() => setMode({ kind: 'add' })}>
              <Plus aria-hidden />
              {t('employees.docs.add')}
            </Button>
          )
        }
      >
        {rows.length === 0 ? (
          <p className="px-5 py-8 text-center text-sm text-muted-foreground">{t('employees.docs.empty')}</p>
        ) : (
          <ul className="divide-y">
            {rows.map((d) => (
              <DocumentRow key={d.id} employeeId={employeeId} document={d} canManage={canManage} canVerify={canVerify} onMode={setMode} />
            ))}
          </ul>
        )}
      </SectionCard>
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
  const [open, setOpen] = useState(false)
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
  const pending = d.active && d.status === 'PENDING'
  const name = d.title || d.fileName
  const more = (d.active && props.canManage) || d.olderFiles.length > 0
  return (
    <ListRow
      icon={FileText}
      off={!d.active}
      title={name}
      badges={
        <>
          {d.active && <Badge variant={d.status === 'VERIFIED' ? 'success' : d.status === 'REJECTED' ? 'destructive' : 'warning'}>{t(`employees.docs.status.${d.status}`)}</Badge>}
          {!d.active && <Badge variant="outline">{t('employees.docs.withdrawnTag')}</Badge>}
          {d.confidential && (
            <Badge variant="outline">
              <Lock aria-hidden />
              {t('employees.docs.confidential')}
            </Badge>
          )}
          {d.active && expiry.kind === 'expired' && <Badge variant="destructive">{t('employees.docs.expired', { count: expiry.days })}</Badge>}
          {d.active && expiry.kind === 'today' && <Badge variant="destructive">{t('employees.docs.expiresToday')}</Badge>}
          {d.active && expiry.kind === 'soon' && <Badge variant="warning">{t('employees.docs.expiresSoon', { count: expiry.days })}</Badge>}
        </>
      }
      actions={
        !rejecting && (
          <>
            {props.canVerify && pending && (
              <>
                <Button size="sm" disabled={act.isPending} onClick={() => act.mutate('verify')}>
                  {t('employees.docs.verify')}
                </Button>
                <Button size="sm" variant="outline" disabled={act.isPending} onClick={() => setRejecting(true)}>
                  {t('employees.docs.reject')}
                </Button>
              </>
            )}
            <Button asChild variant="outline" size="sm">
              <a href={fileUrl(props.employeeId, d.id)} download aria-label={t('letters.download', { reference: name })}>
                <Download aria-hidden />
                {t('letters.col.download')}
              </a>
            </Button>
            {more && (
              <Button size="sm" variant="ghost" aria-expanded={open} aria-label={t('employees.docs.moreFor', { name })} onClick={() => setOpen(!open)}>
                {t('employees.docs.more')}
                <ChevronDown aria-hidden className={open ? 'rotate-180' : ''} />
              </Button>
            )}
          </>
        )
      }
    >
      <p className="mt-0.5">{[d.typeName, d.issueDate && t('employees.docs.issued', { date: date(d.issueDate) }), d.expiryDate && t('employees.docs.expires', { date: date(d.expiryDate) })].filter(Boolean).join(' · ')}</p>
      {d.title && <p className="break-all text-muted-foreground">{d.fileName}</p>}
      {d.remark && <p className="mt-1 break-words whitespace-pre-line">{d.remark}</p>}
      {d.status === 'REJECTED' && d.statusReason && <p className="mt-1 break-words text-danger">{t('employees.docs.rejectedBecause', { reason: d.statusReason })}</p>}
      <p className="mt-0.5 text-muted-foreground">
        {t('employees.docs.uploaded', { who: d.uploadedBy ?? '', date: date(d.uploadedAt.slice(0, 10)) })}
        {d.status === 'VERIFIED' && d.statusBy && ` · ${t('employees.docs.verifiedBy', { who: d.statusBy })}`}
        {d.olderFiles.length > 0 && ` · ${t('employees.docs.older', { count: d.olderFiles.length })}`}
      </p>
      {open && (
        <div className="mt-3 flex flex-col gap-3 border-t pt-3">
          {d.olderFiles.length > 0 && (
            <ul aria-label={t('employees.docs.olderTitle')} className="flex flex-col gap-1">
              {d.olderFiles.map((f) => (
                <li key={f.id} className="break-words">
                  <a className="font-medium break-all underline underline-offset-4" href={fileUrl(props.employeeId, d.id, f.id)} download>
                    {f.fileName}
                  </a>{' '}
                  <span className="text-muted-foreground">{t('employees.docs.replacedOn', { date: date(f.replacedAt.slice(0, 10)) })}</span>
                </li>
              ))}
            </ul>
          )}
          {d.active && props.canManage && (
            <div className="flex flex-wrap gap-2">
              <Button size="sm" variant="outline" onClick={() => props.onMode({ kind: 'replace', document: d })}>
                {t('employees.docs.replace')}
              </Button>
              <Button size="sm" variant="outline" onClick={() => props.onMode({ kind: 'edit', document: d })}>
                {t('employees.docs.change')}
              </Button>
              <Button size="sm" variant="ghost" className="text-muted-foreground" disabled={act.isPending} onClick={() => act.mutate('withdraw')}>
                {t('employees.docs.withdraw')}
              </Button>
            </div>
          )}
        </div>
      )}
      {rejecting && (
        <div className="mt-3 flex max-w-lg flex-col gap-2">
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
    </ListRow>
  )
}
