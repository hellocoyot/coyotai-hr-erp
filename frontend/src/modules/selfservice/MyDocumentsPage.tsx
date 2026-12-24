import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { FolderOpen, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { type DocumentView, expiryState } from '../employee/documentValues'
import { today } from '../employee/employeeValues'
import { MyDocumentForm } from './MyDocumentForm'
import { EmptyState } from '../../components/EmptyState'

/** Me → My documents: the files on my own record. I can add one (HR checks it) and take back one still waiting. */
export function MyDocumentsPage() {
  const { t } = useTranslation()
  const [adding, setAdding] = useState(false)
  const documents = useQuery({
    queryKey: ['me', 'documents'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/documents')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const groups = new Map<string, { typeName: string; items: DocumentView[] }>()
  for (const d of documents.data?.documents ?? []) {
    const group = groups.get(d.typeId) ?? { typeName: d.typeName, items: [] }
    group.items.push(d)
    groups.set(d.typeId, group)
  }
  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title={t('me.docs.title')}
        description={t('me.docs.about')}
        action={
          <Button onClick={() => setAdding(true)}>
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
      {documents.isSuccess && documents.data.missing.length > 0 && (
        <Card className="gap-1 border-amber-300 bg-amber-50 p-4 dark:bg-amber-950/20" data-testid="missing-documents">
          <p className="font-medium">{t('me.docs.missing')}</p>
          <p className="text-sm">{documents.data.missing.map((m) => m.typeName).join(', ')}</p>
        </Card>
      )}
      {documents.isSuccess && groups.size === 0 && <EmptyState icon={FolderOpen}>{t('me.docs.empty')}</EmptyState>}
      {[...groups.entries()].map(([typeId, group]) => (
        <Card key={typeId} className="gap-3 p-5">
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{group.typeName}</h2>
          <ul className="flex flex-col gap-4">
            {group.items.map((d) => (
              <Row key={d.id} document={d} />
            ))}
          </ul>
        </Card>
      ))}
      <Sheet open={adding} onOpenChange={setAdding}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('me.docs.add')}</SheetTitle>
          </SheetHeader>
          {adding && <MyDocumentForm close={() => setAdding(false)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function Row({ document: d }: { document: DocumentView }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const date = (value?: string) => (value ? formatDate(value, dateFormat) : '')
  const expiry = expiryState(d.expiryDate, today())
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
    <li className="flex flex-col gap-1 border-s-2 border-primary/30 ps-4">
      <div className="flex flex-wrap items-center gap-2">
        <a className="font-medium break-all underline-offset-4 hover:underline" href={`/api/v1/me/documents/${d.id}/file`} download>
          {d.title || d.fileName}
        </a>
        <Badge variant={d.status === 'VERIFIED' ? 'success' : d.status === 'REJECTED' ? 'destructive' : 'warning'}>{t(`me.docs.status.${d.status}`)}</Badge>
        {expiry.kind === 'expired' && <Badge variant="destructive">{t('employees.docs.expired', { count: expiry.days })}</Badge>}
        {expiry.kind === 'today' && <Badge variant="destructive">{t('employees.docs.expiresToday')}</Badge>}
        {expiry.kind === 'soon' && <Badge variant="warning">{t('employees.docs.expiresSoon', { count: expiry.days })}</Badge>}
      </div>
      <p className="text-sm text-muted-foreground">
        {[d.title ? d.fileName : '', d.issueDate && t('employees.docs.issued', { date: date(d.issueDate) }), d.expiryDate && t('employees.docs.expires', { date: date(d.expiryDate) })].filter(Boolean).join(' · ')}
      </p>
      {d.remark && <p className="text-sm break-words whitespace-pre-line">{d.remark}</p>}
      {d.status === 'REJECTED' && d.statusReason && <p className="text-sm text-destructive break-words">{t('employees.docs.rejectedBecause', { reason: d.statusReason })}</p>}
      {d.status === 'PENDING' && (
        <div className="pt-1">
          <Button size="sm" variant="ghost" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>
            {t('me.docs.takeBack')}
          </Button>
        </div>
      )}
    </li>
  )
}
