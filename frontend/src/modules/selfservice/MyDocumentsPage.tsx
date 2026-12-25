import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, FileText, FolderOpen, Plus, TriangleAlert } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { type Column, DataTable } from '../../components/DataTable'
import { EmptyState } from '../../components/EmptyState'
import { IconTile } from '../../components/IconTile'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { type DocumentView, expiryState } from '../employee/documentValues'
import { today } from '../employee/employeeValues'
import { MyDocumentForm } from './MyDocumentForm'

/**
 * Me → My documents: what HR still needs first, then every file on my record, the latest on top. I can add one
 * (HR checks it) and take back one still waiting.
 */
export function MyDocumentsPage() {
  const { t } = useTranslation()
  // The kind to begin the form with; an empty text for none, null while the form is closed.
  const [adding, setAdding] = useState<string | null>(null)
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const documents = useQuery({
    queryKey: ['me', 'documents'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/documents')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const rows = [...(documents.data?.documents ?? [])].sort((a, b) => Date.parse(b.uploadedAt) - Date.parse(a.uploadedAt))
  const missing = documents.data?.missing ?? []
  const columns: Column<DocumentView>[] = [
    { key: 'document', head: t('me.docs.col.document'), main: true, cell: (d) => <DocumentCell document={d} /> },
    { key: 'kind', head: t('me.docs.col.kind'), cell: (d) => <span className="break-words">{d.typeName}</span> },
    { key: 'issued', head: t('me.docs.col.issued'), cell: (d) => d.issueDate && <span className="whitespace-nowrap">{formatDate(d.issueDate, dateFormat)}</span> },
    {
      key: 'expires',
      head: t('me.docs.col.expires'),
      cell: (d) =>
        d.expiryDate && (
          <span className="flex flex-col items-start gap-1 whitespace-nowrap">
            {formatDate(d.expiryDate, dateFormat)}
            <ExpiryBadge date={d.expiryDate} />
          </span>
        ),
    },
    {
      key: 'status',
      head: t('me.docs.col.status'),
      cell: (d) => <Badge variant={d.status === 'VERIFIED' ? 'success' : d.status === 'REJECTED' ? 'destructive' : 'warning'}>{t(`me.docs.status.${d.status}`)}</Badge>,
    },
    { key: 'actions', head: t('me.docs.col.actions'), full: true, cell: (d) => <Actions document={d} /> },
  ]
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('me.docs.title')}
        description={t('me.docs.about')}
        action={
          <Button onClick={() => setAdding('')}>
            <Plus aria-hidden />
            {t('me.docs.add')}
          </Button>
        }
      />
      {documents.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {documents.isError && <p role="alert">{t('error.unknown')}</p>}
      {missing.length > 0 && (
        <Card className="gap-0 overflow-hidden border-warning/25 py-0" data-testid="missing-documents">
          <div className="flex items-start gap-3 bg-warning-soft px-4 py-3.5 text-warning sm:px-5">
            <TriangleAlert aria-hidden className="mt-0.5 size-5 shrink-0" />
            <div>
              <h2 className="font-semibold">{t('me.docs.missing')}</h2>
              <p className="text-sm">{t('me.docs.missingAbout')}</p>
            </div>
          </div>
          <ul className="divide-y">
            {missing.map((m) => (
              <li key={m.typeId} className="flex items-center justify-between gap-4 px-4 py-2.5 sm:px-5">
                <span className="min-w-0 text-sm font-medium break-words">{m.typeName}</span>
                <Button size="sm" variant="outline" aria-label={t('me.docs.addNamed', { name: m.typeName })} onClick={() => setAdding(m.typeId)}>
                  <Plus aria-hidden />
                  {t('me.docs.addOne')}
                </Button>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {documents.isSuccess && rows.length === 0 && <EmptyState icon={FolderOpen}>{t('me.docs.empty')}</EmptyState>}
      {rows.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <DataTable wide label={t('me.docs.title')} columns={columns} rows={rows} rowKey={(d) => d.id} />
        </Card>
      )}
      <Sheet open={adding !== null} onOpenChange={(open) => !open && setAdding(null)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('me.docs.add')}</SheetTitle>
          </SheetHeader>
          {adding !== null && <MyDocumentForm startType={adding} close={() => setAdding(null)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function DocumentCell({ document: d }: { document: DocumentView }) {
  const { t } = useTranslation()
  return (
    <div className="flex items-start gap-3.5">
      <IconTile icon={FileText} />
      <div className="min-w-0 self-center">
        <p className="font-semibold break-words">{d.title || d.fileName}</p>
        {d.title && <p className="break-all text-muted-foreground">{d.fileName}</p>}
        {d.remark && <p className="mt-1 break-words whitespace-pre-line">{d.remark}</p>}
        {d.status === 'REJECTED' && d.statusReason && <p className="mt-1 break-words text-danger">{t('employees.docs.rejectedBecause', { reason: d.statusReason })}</p>}
      </div>
    </div>
  )
}

function ExpiryBadge({ date }: { date: string }) {
  const { t } = useTranslation()
  const expiry = expiryState(date, today())
  if (expiry.kind === 'expired') return <Badge variant="destructive">{t('employees.docs.expired', { count: expiry.days })}</Badge>
  if (expiry.kind === 'today') return <Badge variant="destructive">{t('employees.docs.expiresToday')}</Badge>
  if (expiry.kind === 'soon') return <Badge variant="warning">{t('employees.docs.expiresSoon', { count: expiry.days })}</Badge>
  return null
}

function Actions({ document: d }: { document: DocumentView }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const withdraw = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/me/documents/{id}/withdraw', { params: { path: { id: d.id } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('me.docs.withdrawn')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['me'] }),
  })
  return (
    <div className="flex flex-wrap gap-2">
      <Button asChild variant="outline" size="sm">
        <a href={`/api/v1/me/documents/${d.id}/file`} download aria-label={t('letters.download', { reference: d.title || d.fileName })}>
          <Download aria-hidden />
          {t('letters.col.download')}
        </a>
      </Button>
      {d.status === 'PENDING' && (
        <Button size="sm" variant="ghost" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>
          {t('me.docs.takeBack')}
        </Button>
      )}
    </div>
  )
}
