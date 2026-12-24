import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { Button as SubmitButton, Field } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { type LeaveType, Refused, refusedText } from './leaveValues'
import { useLeaveTypes } from './useLeave'

/** Setup → Leave types: the company's kinds of leave. The days and rules are in the leave policies. */
export function LeaveTypeSetup() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const types = useLeaveTypes()
  const [editing, setEditing] = useState<LeaveType | 'new'>()
  const toggle = useMutation({
    mutationFn: async (type: LeaveType) => {
      const { error, response } = await api.PUT('/api/v1/leave-types/{id}/active', { params: { path: { id: type.id } }, body: { active: !type.active } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: () => toast.success(t('setup.saved')),
    onError: (error) => toast.error(refusedText(t, error)),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['leave'] }),
  })
  return (
    <>
      <PageHeader
        title={t('setup.tabs.leave-types')}
        description={t('leave.types.about')}
        action={
          <Button onClick={() => setEditing('new')}>
            <Plus aria-hidden />
            {t('leave.types.add')}
          </Button>
        }
      />
      {types.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {types.isError && <p role="alert">{t('error.unknown')}</p>}
      {types.isSuccess && (
        <Card className="gap-0 py-0">
          <ul className="divide-y">
            {types.data.map((type) => (
              <li key={type.id} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3.5 sm:px-5">
                <div className={`flex min-w-0 flex-col gap-1 ${type.active ? '' : 'opacity-60'}`}>
                  <span className="flex flex-wrap items-center gap-2">
                    <span className="font-medium break-words">{type.name}</span>
                    <Badge variant="secondary">{type.shortCode}</Badge>
                    <Badge variant={type.paid ? 'success' : 'outline'}>{t(type.paid ? 'leave.types.paid' : 'leave.types.unpaid')}</Badge>
                    {!type.active && <Badge variant="outline">{t('setup.off')}</Badge>}
                  </span>
                  {type.kind !== 'STANDARD' && <span className="text-sm text-muted-foreground">{t(`leave.types.kind.${type.kind}`)}</span>}
                </div>
                <div className="flex gap-2">
                  <Button size="sm" variant="outline" aria-label={`${t('setup.edit')}: ${type.name}`} onClick={() => setEditing(type)}>
                    {t('setup.edit')}
                  </Button>
                  {type.kind !== 'LOSS_OF_PAY' && (
                    <Button
                      size="sm"
                      variant="ghost"
                      aria-label={`${t(type.active ? 'setup.switchOff' : 'setup.switchOn')}: ${type.name}`}
                      disabled={toggle.isPending}
                      onClick={() => toggle.mutate(type)}
                    >
                      {t(type.active ? 'setup.switchOff' : 'setup.switchOn')}
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Sheet open={!!editing} onOpenChange={(open) => !open && setEditing(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t(editing === 'new' ? 'leave.types.add' : 'leave.types.change')}</SheetTitle>
          </SheetHeader>
          {editing && <TypeForm key={editing === 'new' ? 'new' : editing.id} type={editing === 'new' ? undefined : editing} close={() => setEditing(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}

function TypeForm({ type, close }: { type?: LeaveType; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [name, setName] = useState(type?.name ?? '')
  const [shortCode, setShortCode] = useState(type?.shortCode ?? '')
  const [paid, setPaid] = useState(type?.paid ?? true)
  const fixed = !!type && (type.inPolicies || type.kind !== 'STANDARD')
  const save = useMutation({
    mutationFn: async () => {
      const body = { name: name.trim(), shortCode: shortCode.trim(), paid, version: type?.version }
      const result = type ? await api.PUT('/api/v1/leave-types/{id}', { params: { path: { id: type.id } }, body }) : await api.POST('/api/v1/leave-types', { body })
      if (!result.response.ok) throw new Refused(result.error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['leave'] })
      toast.success(t('setup.saved'))
      close()
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <Field label={`${t('setup.name')} *`} maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
      <Field label={`${t('leave.types.code')} *`} maxLength={10} value={shortCode} onChange={(e) => setShortCode(e.target.value)} />
      <div className="flex flex-col gap-1">
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={paid} disabled={fixed} onChange={(e) => setPaid(e.target.checked)} />
          {t('leave.types.isPaid')}
        </label>
        {fixed && <p className="text-sm text-muted-foreground">{t('leave.types.paidFixed')}</p>}
      </div>
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {refusedText(t, save.error)}
        </p>
      )}
      <SubmitButton busy={save.isPending}>{t('setup.save')}</SubmitButton>
    </form>
  )
}
