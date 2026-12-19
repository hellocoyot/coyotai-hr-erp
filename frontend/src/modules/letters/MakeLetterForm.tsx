import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api } from '../../api/client'
import { Button, SelectField } from '../../components/Form'
import { ExtraFields } from './ExtraFields'
import { blankExtras, buildExtrasSchema, cleanExtras, KINDS, type Kind, letterError } from './letterValues'
import { openPdf, useLetterTemplates } from './useLetterTemplates'

/** Make one letter for one person: choose the kind, fill the few values it asks for, preview, then make it. */
export function MakeLetterForm({ employeeId, close }: { employeeId: string; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const templates = useLetterTemplates()
  const [kind, setKind] = useState<Kind>('APPOINTMENT')
  const [values, setValues] = useState<Record<string, string>>({})
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [email, setEmail] = useState(false)
  const [problem, setProblem] = useState('')
  const extras = templates.data?.find((x) => x.kind === kind)?.extras ?? []

  const check = () => {
    const found = buildExtrasSchema(extras).safeParse({ ...blankExtras(extras), ...values })
    const next: Record<string, string> = {}
    if (!found.success) {
      for (const issue of found.error.issues) next[String(issue.path[0])] = t(issue.message)
    }
    setErrors(next)
    setProblem('')
    return found.success
  }
  const fail = (error: { code: string; field?: string }) => {
    if (error.code === 'letter.extra' && error.field) setErrors({ [error.field]: t('error.letter.extra') })
    else setProblem(t(`error.${error.code}`, { field: error.field, defaultValue: t('error.unknown') }))
  }
  const body = () => ({ kind, extras: cleanExtras(values) })

  const preview = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/employees/{id}/letters/preview', {
        params: { path: { id: employeeId } },
        body: body(),
        parseAs: 'blob',
      })
      if (!response.ok || !data) throw letterError(error)
      openPdf(data as Blob)
    },
    onError: fail,
  })
  const make = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/employees/{id}/letters', {
        params: { path: { id: employeeId } },
        body: { ...body(), email },
      })
      if (!response.ok || !data) throw letterError(error)
      return data
    },
    onSuccess: async (made) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'letters'] }),
        queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'documents'] }),
        queryClient.invalidateQueries({ queryKey: ['letters'] }),
      ])
      if (made.emailFailed) toast.warning(t('letters.madeEmailFailed', { reference: made.reference }))
      else toast.success(t(made.emailed ? 'letters.madeAndEmailed' : 'letters.made', { reference: made.reference }))
      close()
    },
    onError: fail,
  })

  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-4 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        if (check()) make.mutate()
      }}
    >
      <SelectField
        label={t('letters.kindLabel')}
        value={kind}
        onChange={(event) => {
          setKind(event.target.value as Kind)
          setValues({})
          setErrors({})
        }}
      >
        {KINDS.map((k) => (
          <option key={k} value={k}>
            {t(`letters.kind.${k}`)}
          </option>
        ))}
      </SelectField>
      <ExtraFields extras={extras} values={values} errors={errors} onChange={(key, value) => setValues((v) => ({ ...v, [key]: value }))} />
      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" className="size-4" checked={email} onChange={(event) => setEmail(event.target.checked)} />
        {t('letters.emailIt')}
      </label>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <PlainButton type="button" variant="outline" size="lg" disabled={preview.isPending || templates.isPending} onClick={() => check() && preview.mutate()}>
          {t('letters.preview')}
        </PlainButton>
        <Button busy={make.isPending}>{t('letters.make')}</Button>
        <PlainButton type="button" variant="ghost" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
