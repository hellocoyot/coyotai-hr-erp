import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { Button, Field, controlClass } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { insertField, letterError, type TemplateView, wordingProblem } from './letterValues'
import { openPdf, useLetterTemplates } from './useLetterTemplates'

/** Setup → Letter templates: the wording of each letter, with fields filled from the employee's record. */
export function LetterTemplates() {
  const { t } = useTranslation()
  const templates = useLetterTemplates()
  const [editing, setEditing] = useState<TemplateView>()
  return (
    <>
      <PageHeader title={t('setup.tabs.letter-templates')} description={t('setup.about.letter-templates')} />
      {templates.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-16 w-full" />
          ))}
        </div>
      )}
      {templates.isError && <p role="alert">{t('error.unknown')}</p>}
      {templates.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="divide-y">
            {templates.data.map((x) => (
              <li key={x.kind} className="flex items-center justify-between gap-3 px-4 py-3.5 sm:px-5">
                <div className="min-w-0">
                  <p className="font-medium break-words">{x.name}</p>
                  <p className="text-sm text-muted-foreground">{t('letters.templateLine', { kind: t(`letters.kind.${x.kind}`), version: x.templateVersion })}</p>
                </div>
                <PlainButton variant="ghost" size="sm" onClick={() => setEditing(x)}>
                  {x.canEdit ? t('setup.edit') : t('letters.view')}
                </PlainButton>
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Sheet open={!!editing} onOpenChange={(open) => !open && setEditing(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-xl" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{editing ? t('letters.editTitle', { kind: t(`letters.kind.${editing.kind}`) }) : ''}</SheetTitle>
          </SheetHeader>
          {editing && <TemplateForm key={`${editing.kind}-${editing.version}`} template={editing} close={() => setEditing(undefined)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}

function TemplateForm({ template, close }: { template: TemplateView; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const area = useRef<HTMLTextAreaElement>(null)
  const [name, setName] = useState(template.name)
  const [body, setBody] = useState(template.body)
  const [problem, setProblem] = useState('')
  const check = () => {
    const found = wordingProblem(name, body, template.fields)
    const message = found ? t(found.key, { field: found.field }) : ''
    setProblem(message)
    return !found
  }
  const insert = (field: string) => {
    const box = area.current
    const next = insertField(body, box?.selectionStart ?? body.length, box?.selectionEnd ?? body.length, field)
    setBody(next.text)
    requestAnimationFrame(() => {
      box?.focus()
      box?.setSelectionRange(next.cursor, next.cursor)
    })
  }
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/letter-templates/{kind}', {
        params: { path: { kind: template.kind } },
        body: { version: template.version, name: name.trim(), body },
      })
      if (!response.ok) throw letterError(error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['letter-templates'] })
      toast.success(t('setup.saved'))
      close()
    },
    onError: (error: { code: string; field?: string }) => setProblem(t(`error.${error.code}`, { field: error.field, defaultValue: t('error.unknown') })),
  })
  const preview = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/letter-templates/{kind}/preview', {
        params: { path: { kind: template.kind } },
        body: { body },
        parseAs: 'blob',
      })
      if (!response.ok || !data) throw letterError(error)
      openPdf(data as Blob)
    },
    onError: (error: { code: string; field?: string }) => setProblem(t(`error.${error.code}`, { field: error.field, defaultValue: t('error.unknown') })),
  })
  const canEdit = template.canEdit
  return (
    <div className="flex flex-col gap-4 px-5 pb-6">
      {template.name.includes('SAMPLE') && <p className="rounded-md bg-amber-50 p-3 text-sm dark:bg-amber-950/20">{t('letters.sampleNote')}</p>}
      <Field label={t('letters.name')} value={name} maxLength={120} disabled={!canEdit} onChange={(event) => setName(event.target.value)} />
      <div className="flex flex-col gap-1.5">
        <label htmlFor="letter-body" className="text-sm font-medium">
          {t('letters.wording')}
        </label>
        <textarea
          id="letter-body"
          ref={area}
          rows={16}
          className={`${controlClass} h-auto py-2 font-mono text-sm`}
          value={body}
          readOnly={!canEdit}
          onChange={(event) => setBody(event.target.value)}
        />
        <p className="text-xs text-muted-foreground">{t('letters.wordingHelp')}</p>
      </div>
      <div className="flex flex-col gap-2">
        <p className="text-sm font-medium">{t('letters.fields')}</p>
        <div className="flex flex-wrap gap-1.5">
          {template.fields.map((field) => (
            <PlainButton key={field} type="button" size="sm" variant="outline" disabled={!canEdit} onClick={() => insert(field)}>
              {field}
            </PlainButton>
          ))}
        </div>
      </div>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <PlainButton type="button" variant="outline" size="lg" disabled={preview.isPending} onClick={() => check() && preview.mutate()}>
          {t('letters.preview')}
        </PlainButton>
        {canEdit && (
          <form
            onSubmit={(event) => {
              event.preventDefault()
              if (check()) save.mutate()
            }}
          >
            <Button busy={save.isPending}>{t('setup.save')}</Button>
          </form>
        )}
        <PlainButton type="button" variant="ghost" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </div>
  )
}
