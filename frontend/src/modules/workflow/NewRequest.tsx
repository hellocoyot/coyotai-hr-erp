import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'

/** The side panel to send a request of one's own. */
export function NewRequestSheet({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (open: boolean) => void; onDone: (id: string) => void }) {
  const { t } = useTranslation()
  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent side="right" className="w-full sm:max-w-md">
        <SheetHeader>
          <SheetTitle>{t('approvals.new')}</SheetTitle>
          <SheetDescription>{t('approvals.newAbout')}</SheetDescription>
        </SheetHeader>
        <NewRequest onDone={onDone} />
      </SheetContent>
    </Sheet>
  )
}

function NewRequest({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useTranslation()
  const types = useQuery({
    queryKey: ['approvals', 'types'],
    queryFn: async () => (await api.GET('/api/v1/approvals/types')).data ?? [],
  })
  const [type, setType] = useState('')
  const [title, setTitle] = useState('')
  const [summary, setSummary] = useState('')
  const [problem, setProblem] = useState('')
  const queryClient = useQueryClient()
  const send = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/approvals/requests', {
        body: { type: type || types.data?.[0]?.code || '', title, summary },
      })
      if (!response.ok || !data) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
      return data.id
    },
    onSuccess: async (id) => {
      toast.success(t('approvals.sent'))
      await queryClient.invalidateQueries({ queryKey: ['approvals'] })
      onDone(id)
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        if (!title.trim()) {
          setProblem(t('error.check'))
          return
        }
        send.mutate()
      }}
    >
      {(types.data?.length ?? 0) > 1 && (
        <SelectField label={t('approvals.kind')} value={type} onChange={(e) => setType(e.target.value)}>
          {types.data?.map((entry) => (
            <option key={entry.code} value={entry.code}>
              {entry.label}
            </option>
          ))}
        </SelectField>
      )}
      <Field label={t('approvals.titleField')} value={title} maxLength={200} onChange={(e) => setTitle(e.target.value)} />
      <TextareaField label={t('approvals.details')} value={summary} maxLength={2000} onChange={(e) => setSummary(e.target.value)} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <Button busy={send.isPending}>{t('approvals.send')}</Button>
    </form>
  )
}
