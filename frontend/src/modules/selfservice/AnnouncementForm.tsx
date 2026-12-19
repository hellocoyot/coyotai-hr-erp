import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { ACCEPT, fileProblem } from '../employee/documentValues'
import { useJobChoices } from '../employee/useJobChoices'
import {
  ANNOUNCEMENT_SCOPES,
  type AnnouncementFormValues,
  type AnnouncementScope,
  type AnnouncementView,
  announcementFields,
  announcementProblem,
  blankAnnouncement,
  fromAnnouncement,
} from './announcementValues'

export type AnnouncementMode = { kind: 'add' } | { kind: 'edit'; announcement: AnnouncementView }

/** Post an announcement (with an optional file), or change the text, who it is for or the end date. */
export function AnnouncementForm({ mode, close }: { mode: AnnouncementMode; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState('')
  const [problem, setProblem] = useState('')
  const [values, setValues] = useState<AnnouncementFormValues>(mode.kind === 'add' ? blankAnnouncement() : fromAnnouncement(mode.announcement))
  const adding = mode.kind === 'add'
  const targets =
    values.scopeType === 'LEGAL_ENTITY' ? choices.data?.legalEntities : values.scopeType === 'BRANCH' ? choices.data?.branches : values.scopeType === 'DEPARTMENT' ? choices.data?.departments : []
  const set = <K extends keyof AnnouncementFormValues>(key: K, value: AnnouncementFormValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      const noQuery = {} as never
      if (mode.kind === 'add') {
        const body = new FormData()
        for (const [key, value] of Object.entries(announcementFields(values, true))) body.append(key, value)
        if (file) body.append('file', file)
        const { error, response } = await api.POST('/api/v1/announcements', { params: { query: noQuery }, body: { file: '' }, bodySerializer: () => body })
        if (!response.ok) throw new Error(errorCode(error))
      } else {
        const form = new URLSearchParams()
        for (const [key, value] of Object.entries(announcementFields(values, false))) form.append(key, value)
        form.append('version', String(mode.announcement.version))
        const { error, response } = await api.PUT('/api/v1/announcements/{id}', {
          params: { path: { id: mode.announcement.id }, query: noQuery },
          body: {} as never,
          bodySerializer: () => form,
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        })
        if (!response.ok) throw new Error(errorCode(error))
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['announcements'] })
      await queryClient.invalidateQueries({ queryKey: ['me'] })
      toast.success(t('me.announcements.saved'))
      close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = announcementProblem(values, new Date().toISOString().slice(0, 10))
    setProblem(found ? t(found) : '')
    if (!found) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-4 pb-6" onSubmit={submit}>
      <Field label={`${t('me.announcements.fieldTitle')} *`} maxLength={200} value={values.title} onChange={(e) => set('title', e.target.value)} />
      <TextareaField label={`${t('me.announcements.fieldBody')} *`} maxLength={4000} rows={6} value={values.body} onChange={(e) => set('body', e.target.value)} />
      <SelectField label={t('me.announcements.fieldWho')} value={values.scopeType} onChange={(e) => setValues((v) => ({ ...v, scopeType: e.target.value as AnnouncementScope, scopeId: '' }))}>
        {ANNOUNCEMENT_SCOPES.map((s) => (
          <option key={s} value={s}>
            {t(`me.policies.scope.${s}`)}
          </option>
        ))}
      </SelectField>
      {values.scopeType !== 'COMPANY' && (
        <SelectField label={t(`me.policies.target.${values.scopeType}`)} value={values.scopeId} onChange={(e) => set('scopeId', e.target.value)}>
          <option value="" />
          {(targets ?? []).filter((x) => x.active).map((x) => (
            <option key={x.id} value={x.id}>
              {x.name}
            </option>
          ))}
        </SelectField>
      )}
      <Field label={t('me.announcements.fieldExpires')} type="date" value={values.expiresOn} onChange={(e) => set('expiresOn', e.target.value)} />
      {adding && (
        <>
          <div className="flex flex-col gap-1">
            <input
              ref={input}
              type="file"
              accept={ACCEPT}
              className="sr-only"
              aria-label={t('employees.docs.file')}
              onChange={(event) => {
                const picked = event.target.files?.[0] ?? null
                event.target.value = ''
                const bad = picked ? fileProblem(picked) : null
                setFileError(bad ? t(bad) : '')
                setFile(bad ? null : picked)
              }}
            />
            <PlainButton type="button" variant="outline" size="lg" onClick={() => input.current?.click()}>
              {file ? file.name : t('me.announcements.attach')}
            </PlainButton>
            <p className="text-xs text-muted-foreground">{t('employees.docs.fileHint')}</p>
            {fileError && (
              <p role="alert" className="text-sm text-destructive">
                {fileError}
              </p>
            )}
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" className="size-4" checked={values.alsoEmail} onChange={(event) => set('alsoEmail', event.target.checked)} />
            {t('me.announcements.alsoEmail')}
          </label>
        </>
      )}
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || t(`error.${save.error?.message}`, t('error.check'))}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={save.isPending}>{adding ? t('me.announcements.post') : t('setup.save')}</Button>
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
