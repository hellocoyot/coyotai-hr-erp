import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { MessageSquareText } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, TextareaField } from '../../components/Form'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'

type Wording = components['schemas']['NotificationWording']

/** The wording of one message, to change or put back. */
function WordingForm({ wording, close }: { wording: Wording; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [subject, setSubject] = useState(wording.subject)
  const [body, setBody] = useState(wording.body)
  const [problem, setProblem] = useState('')
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['notifications', 'wording'] })
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/notifications/wording/{type}', {
        params: { path: { type: wording.type } },
        body: { subject, body },
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'check')
    },
    onSuccess: async () => {
      toast.success(t('notifications.wordingSaved'))
      await refresh()
      close()
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.check'))),
  })
  const reset = useMutation({
    mutationFn: async () => {
      await api.DELETE('/api/v1/notifications/wording/{type}', { params: { path: { type: wording.type } } })
    },
    onSuccess: async () => {
      toast.success(t('notifications.wordingReset'))
      await refresh()
      close()
    },
  })

  return (
    <form
      noValidate
      className="flex flex-col gap-4 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <p className="rounded-lg bg-accent/60 px-3.5 py-2.5 text-sm">
        {t('notifications.canUse')} {wording.placeholders.map((name) => `{${name}}`).join(', ')}
      </p>
      <Field label={t('notifications.subject')} value={subject} onChange={(e) => setSubject(e.target.value)} />
      <TextareaField label={t('notifications.message')} rows={6} value={body} onChange={(e) => setBody(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={save.isPending}>{t('setup.save')}</Button>
        {wording.customised && (
          <PlainButton type="button" variant="outline" size="lg" disabled={reset.isPending} onClick={() => reset.mutate()}>
            {t('notifications.useOriginal')}
          </PlainButton>
        )}
        <PlainButton type="button" variant="ghost" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}

/** Setup → Notification messages: every message the company sends; one opens to change its wording. */
export function WordingPage() {
  const { t } = useTranslation()
  const [open, setOpen] = useState<Wording>()
  const wordings = useQuery({
    queryKey: ['notifications', 'wording'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/notifications/wording')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  return (
    <>
      <PageHeader title={t('notifications.wordingTitle')} description={t('notifications.wordingAbout')} />
      {wordings.isPending && <Skeleton className="h-40 w-full" />}
      {wordings.isError && <p role="alert">{t('error.unknown')}</p>}
      {wordings.isSuccess && (
        <ListCard label={t('notifications.wordingTitle')}>
          {wordings.data.map((wording) => (
            <ListRow
              key={wording.type}
              compact
              icon={MessageSquareText}
              title={wording.label}
              badges={wording.customised && <Badge variant="info">{t('notifications.yours')}</Badge>}
              actions={
                <PlainButton variant="outline" size="sm" aria-label={`${t('setup.edit')}: ${wording.label}`} onClick={() => setOpen(wording)}>
                  {t('setup.edit')}
                </PlainButton>
              }
            >
              <p className="line-clamp-2 break-words text-muted-foreground">{wording.subject}</p>
            </ListRow>
          ))}
        </ListCard>
      )}
      <Sheet open={!!open} onOpenChange={(next) => !next && setOpen(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{open?.label}</SheetTitle>
          </SheetHeader>
          {open && <WordingForm key={open.type} wording={open} close={() => setOpen(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
