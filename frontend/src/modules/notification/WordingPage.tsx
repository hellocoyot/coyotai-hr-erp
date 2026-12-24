import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, TextareaField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'

type Wording = components['schemas']['NotificationWording']

function One({ wording }: { wording: Wording }) {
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
      setProblem('')
      toast.success(t('notifications.wordingSaved'))
      await refresh()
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
    },
  })

  return (
    <Card className="gap-3 p-5">
      <div>
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{wording.label}</h2>
        <p className="text-sm text-muted-foreground">
          {t('notifications.canUse')} {wording.placeholders.map((name) => `{${name}}`).join(', ')}
        </p>
      </div>
      <form
        noValidate
        className="flex flex-col gap-3"
        onSubmit={(event) => {
          event.preventDefault()
          save.mutate()
        }}
      >
        <Field label={t('notifications.subject')} value={subject} onChange={(e) => setSubject(e.target.value)} />
        <TextareaField label={t('notifications.message')} value={body} onChange={(e) => setBody(e.target.value)} />
        {problem && (
          <p role="alert" className="text-sm text-destructive">
            {problem}
          </p>
        )}
        <div className="flex flex-wrap items-center gap-3">
          <div className="min-w-32">
            <Button busy={save.isPending}>{t('setup.save')}</Button>
          </div>
          {wording.customised && (
            <PlainButton type="button" variant="outline" disabled={reset.isPending} onClick={() => reset.mutate()}>
              {t('notifications.useOriginal')}
            </PlainButton>
          )}
        </div>
      </form>
    </Card>
  )
}

export function WordingPage() {
  const { t } = useTranslation()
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
      <div className="flex flex-col gap-4">
        {wordings.data?.map((wording) => (
          // A new key loads the saved or original wording into the form.
          <One key={`${wording.type}-${wording.customised}-${wording.subject}-${wording.body}`} wording={wording} />
        ))}
      </div>
    </>
  )
}
