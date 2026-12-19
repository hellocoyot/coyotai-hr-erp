import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { useDocumentTypes } from './useDocumentTypes'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import {
  ACCEPT,
  blankDocument,
  buildDocumentSchema,
  type DocumentFormValues,
  type DocumentTypeView,
  type DocumentView,
  fileProblem,
  fromDocument,
  toFormData,
} from './documentValues'

export type DocumentMode = { kind: 'add' } | { kind: 'replace'; document: DocumentView } | { kind: 'edit'; document: DocumentView }

type Props = { employeeId: string; mode: DocumentMode; close: () => void }

/** Add a document, put a new file on one, or change its dates and notes. */
export function DocumentForm({ employeeId, mode, close }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const types = useDocumentTypes()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState('')
  const existing = mode.kind === 'add' ? undefined : mode.document
  const needsFile = mode.kind !== 'edit'
  const form = useForm<DocumentFormValues>({
    resolver: zodResolver(buildDocumentSchema(mode.kind === 'add')),
    defaultValues: existing ? fromDocument(existing) : blankDocument(),
  })
  const { register, formState } = form
  const chosenId = useWatch({ control: form.control, name: 'typeId' })
  const err = (name: keyof DocumentFormValues) => {
    const message = formState.errors[name]?.message as string | undefined
    return message ? t(message) : undefined
  }
  const chosen = mode.kind === 'add' ? (types.data ?? []).find((x: DocumentTypeView) => x.id === chosenId) : undefined
  const expires = mode.kind === 'add' ? !!chosen?.hasExpiry : !!existing?.typeHasExpiry

  const save = useMutation({
    mutationFn: async (values: DocumentFormValues) => {
      if (needsFile && !file) {
        setFileError(t('employees.docs.errors.fileMissing'))
        throw new Error('file.missing')
      }
      const body = toFormData({ ...values, expiryDate: expires ? values.expiryDate : '' }, file, existing?.version)
      // The fields travel in the form body, not in the address, so a remark never ends up in a log of addresses.
      const noQuery = {} as never
      if (mode.kind === 'add') {
        const { error, response } = await api.POST('/api/v1/employees/{id}/documents', {
          params: { path: { id: employeeId }, query: noQuery },
          body: { file: '' },
          bodySerializer: () => body,
        })
        if (!response.ok) throw new Error(errorCode(error))
      } else if (mode.kind === 'replace') {
        const { error, response } = await api.POST('/api/v1/employees/{id}/documents/{documentId}/file', {
          params: { path: { id: employeeId, documentId: mode.document.id }, query: noQuery },
          body: { file: '' },
          bodySerializer: () => body,
        })
        if (!response.ok) throw new Error(errorCode(error))
      } else {
        const form = new URLSearchParams()
        const sent = fields(values, expires)
        for (const [key, value] of Object.entries(sent)) if (value) form.append(key, value)
        form.append('version', String(mode.document.version))
        const { error, response } = await api.PUT('/api/v1/employees/{id}/documents/{documentId}', {
          params: { path: { id: employeeId, documentId: mode.document.id }, query: noQuery },
          body: {} as never, // the real body is built by the serializer below
          bodySerializer: () => form,
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        })
        if (!response.ok) throw new Error(errorCode(error))
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'documents'] })
      await queryClient.invalidateQueries({ queryKey: ['pending-documents'] })
      toast.success(t('employees.docs.saved'))
      close()
    },
  })

  return (
    <form noValidate className="flex flex-col gap-5 px-4 pb-6" onSubmit={form.handleSubmit((v) => save.mutate(v))}>
      {mode.kind === 'add' && (
        <SelectField label={`${t('employees.docs.kind')} *`} error={err('typeId')} {...register('typeId')}>
          <option value="" />
          {(types.data ?? []).filter((x: DocumentTypeView) => x.active).map((x: DocumentTypeView) => (
            <option key={x.id} value={x.id}>
              {x.name}
            </option>
          ))}
        </SelectField>
      )}
      {mode.kind !== 'add' && <p className="text-sm font-medium">{existing?.typeName}</p>}
      <Field label={t('employees.docs.title')} maxLength={200} error={err('title')} {...register('title')} />
      {needsFile && (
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
              const problem = picked ? fileProblem(picked) : null
              setFileError(problem ? t(problem) : '')
              setFile(problem ? null : picked)
            }}
          />
          <PlainButton type="button" variant="outline" size="lg" onClick={() => input.current?.click()}>
            {file ? file.name : t(mode.kind === 'replace' ? 'employees.docs.chooseNew' : 'employees.docs.choose')}
          </PlainButton>
          <p className="text-xs text-muted-foreground">{t('employees.docs.fileHint')}</p>
          {fileError && (
            <p role="alert" className="text-sm text-destructive">
              {fileError}
            </p>
          )}
        </div>
      )}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={t('employees.docs.issueDate')} type="date" error={err('issueDate')} {...register('issueDate')} />
        {expires && <Field label={t('employees.docs.expiryDate')} type="date" error={err('expiryDate')} {...register('expiryDate')} />}
      </div>
      <TextareaField label={t('employees.docs.remark')} maxLength={500} error={err('remark')} {...register('remark')} />
      {save.isError && save.error.message !== 'file.missing' && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${save.error.message}`, t('error.check'))}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={save.isPending}>{t('setup.save')}</Button>
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}

function fields(values: DocumentFormValues, expires: boolean) {
  return {
    title: values.title.trim() || undefined,
    issueDate: values.issueDate || undefined,
    expiryDate: expires ? values.expiryDate || undefined : undefined,
    remark: values.remark.trim() || undefined,
  }
}
