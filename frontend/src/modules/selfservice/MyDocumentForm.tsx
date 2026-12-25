import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { ACCEPT, fileProblem } from '../employee/documentValues'

/** Add a document to my own file. HR checks it before it counts. `startType` is the kind to begin with. */
export function MyDocumentForm({ startType = '', close }: { startType?: string; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState('')
  const [typeId, setTypeId] = useState(startType)
  const [title, setTitle] = useState('')
  const [issueDate, setIssueDate] = useState('')
  const [expiryDate, setExpiryDate] = useState('')
  const [remark, setRemark] = useState('')
  const [typeError, setTypeError] = useState('')
  const types = useQuery({
    queryKey: ['me', 'document-types'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/me/document-types')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const chosen = (types.data ?? []).find((x) => x.id === typeId)
  const save = useMutation({
    mutationFn: async () => {
      const body = new FormData()
      body.append('file', file as File)
      body.append('typeId', typeId)
      if (title.trim()) body.append('title', title.trim())
      if (issueDate) body.append('issueDate', issueDate)
      if (chosen?.hasExpiry && expiryDate) body.append('expiryDate', expiryDate)
      if (remark.trim()) body.append('remark', remark.trim())
      const { error, response } = await api.POST('/api/v1/me/documents', {
        params: { query: {} as never },
        body: { file: '' },
        bodySerializer: () => body,
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['me'] })
      toast.success(t('me.docs.sent'))
      close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    setTypeError(chosen ? '' : t('employees.docs.errors.type'))
    setFileError(file ? '' : t('employees.docs.errors.fileMissing'))
    if (chosen && file) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <p className="text-sm text-muted-foreground">{t('me.docs.formAbout')}</p>
      <SelectField label={`${t('employees.docs.kind')} *`} error={typeError} value={typeId} onChange={(e) => setTypeId(e.target.value)}>
        <option value="" />
        {(types.data ?? []).map((x) => (
          <option key={x.id} value={x.id}>
            {x.name}
          </option>
        ))}
      </SelectField>
      <Field label={t('employees.docs.title')} maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} />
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
          {file ? file.name : t('employees.docs.choose')}
        </PlainButton>
        <p className="text-xs text-muted-foreground">{t('employees.docs.fileHint')}</p>
        {fileError && (
          <p role="alert" className="text-sm text-destructive">
            {fileError}
          </p>
        )}
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={t('employees.docs.issueDate')} type="date" value={issueDate} onChange={(e) => setIssueDate(e.target.value)} />
        {chosen?.hasExpiry && <Field label={t('employees.docs.expiryDate')} type="date" value={expiryDate} onChange={(e) => setExpiryDate(e.target.value)} />}
      </div>
      <TextareaField label={t('employees.docs.remark')} maxLength={500} value={remark} onChange={(e) => setRemark(e.target.value)} />
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${save.error.message}`, t('error.check'))}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={save.isPending}>{t('me.docs.send')}</Button>
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
