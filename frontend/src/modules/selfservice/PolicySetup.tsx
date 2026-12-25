import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { BookOpen, Download, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useJobChoices } from '../employee/useJobChoices'
import { PolicyForm, type PolicyMode } from './PolicyForm'
import { EmptyState } from '../../components/EmptyState'

/** Setup → Policies: the files employees read under Me → Policies, and who sees each one. */
export function PolicySetup() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const choices = useJobChoices()
  const [mode, setMode] = useState<PolicyMode>()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const policies = useQuery({
    queryKey: ['policies'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/policies')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const names = new Map<string, string>(
    [...(choices.data?.legalEntities ?? []), ...(choices.data?.branches ?? []), ...(choices.data?.departments ?? [])].map((x) => [x.id, x.name]),
  )
  const toggle = useMutation({
    mutationFn: async (p: { id: string; active: boolean }) => {
      const { response } = await api.PUT('/api/v1/policies/{id}/active', { params: { path: { id: p.id } }, body: { active: p.active } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => toast.success(t('me.policies.saved')),
    onError: () => toast.error(t('error.unknown')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['policies'] }).then(() => queryClient.invalidateQueries({ queryKey: ['me', 'policies'] })),
  })
  const title = mode ? t(`me.policies.dialog.${mode.kind}`) : ''
  return (
    <>
      <PageHeader
        title={t('setup.tabs.policies')}
        description={t('me.policies.setupAbout')}
        action={
          <Button onClick={() => setMode({ kind: 'add' })}>
            <Plus aria-hidden />
            {t('me.policies.add')}
          </Button>
        }
      />
      {policies.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {policies.isError && <p role="alert">{t('error.unknown')}</p>}
      {policies.isSuccess && policies.data.length === 0 && <EmptyState icon={BookOpen}>{t('me.policies.setupNone')}</EmptyState>}
      {policies.isSuccess && policies.data.length > 0 && (
        <ListCard label={t('setup.tabs.policies')}>
          {policies.data.map((p) => (
            <ListRow
              key={p.id}
              icon={BookOpen}
              title={p.title}
              off={!p.active}
              badges={!p.active && <Badge variant="outline">{t('me.policies.off')}</Badge>}
              actions={
                <>
                  <Button size="sm" variant="outline" onClick={() => setMode({ kind: 'replace', policy: p })}>
                    {t('employees.docs.replace')}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setMode({ kind: 'edit', policy: p })}>
                    {t('employees.docs.change')}
                  </Button>
                  <Button size="sm" variant="ghost" className="text-muted-foreground" disabled={toggle.isPending} onClick={() => toggle.mutate({ id: p.id, active: !p.active })}>
                    {t(p.active ? 'me.policies.switchOff' : 'me.policies.switchOn')}
                  </Button>
                </>
              }
            >
              {p.note && <p className="mt-0.5 break-words whitespace-pre-line">{p.note}</p>}
              <p className="mt-0.5 break-words text-muted-foreground">
                {p.scopeType === 'COMPANY' ? t('me.policies.scope.COMPANY') : `${t(`me.policies.scope.${p.scopeType}`)}: ${names.get(p.scopeId ?? '') ?? ''}`} ·{' '}
                {t('me.policies.updated', { date: formatDate(p.fileUploadedAt.slice(0, 10), dateFormat) })}
              </p>
              <a className="mt-1.5 flex w-fit items-center gap-1.5 font-medium break-all text-accent-foreground underline-offset-4 hover:underline" href={`/api/v1/policies/${p.id}/file`} download>
                <Download aria-hidden className="size-4 shrink-0" />
                {p.fileName}
              </a>
              {p.olderFiles.length > 0 && (
                <details className="mt-1.5">
                  <summary className="w-fit cursor-pointer text-muted-foreground">{t('employees.docs.older', { count: p.olderFiles.length })}</summary>
                  <ul className="mt-1 flex flex-col gap-1 ps-4">
                    {p.olderFiles.map((f) => (
                      <li key={f.id}>
                        <a className="underline-offset-4 hover:underline" href={`/api/v1/policies/${p.id}/file?older=${f.id}`} download>
                          {f.fileName}
                        </a>{' '}
                        <span className="text-muted-foreground">{t('employees.docs.replacedOn', { date: formatDate(f.replacedAt.slice(0, 10), dateFormat) })}</span>
                      </li>
                    ))}
                  </ul>
                </details>
              )}
            </ListRow>
          ))}
        </ListCard>
      )}
      <Sheet open={!!mode} onOpenChange={(open) => !open && setMode(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{title}</SheetTitle>
          </SheetHeader>
          {mode && <PolicyForm key={`${mode.kind}-${'policy' in mode ? mode.policy.id : ''}`} mode={mode} close={() => setMode(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
