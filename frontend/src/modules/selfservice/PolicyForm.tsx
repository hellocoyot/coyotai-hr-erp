import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { ACCEPT, fileProblem } from '../employee/documentValues'
import { useJobChoices } from '../employee/useJobChoices'
import { blankPolicy, fromPolicy, type PolicyFormValues, type PolicyScope, type PolicyView, policyFields, policyProblem, SCOPES } from './policyValues'

export type PolicyMode = { kind: 'add' } | { kind: 'edit'; policy: PolicyView } | { kind: 'replace'; policy: PolicyView }

/** Add a policy, change who sees it, or put a new file on it. */
export function PolicyForm({ mode, close }: { mode: PolicyMode; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [fileError, setFileError] = useState('')
  const [problem, setProblem] = useState('')
  const [values, setValues] = useState<PolicyFormValues>(mode.kind === 'add' ? blankPolicy() : fromPolicy(mode.policy))
  const needsFile = mode.kind !== 'edit'
  const targets =
    values.scopeType === 'LEGAL_ENTITY' ? choices.data?.legalEntities : values.scopeType === 'BRANCH' ? choices.data?.branches : values.scopeType === 'DEPARTMENT' ? choices.data?.departments : []
  const set = <K extends keyof PolicyFormValues>(key: K, value: PolicyFormValues[K]) => setValues((v) => ({ ...v, [key]: value }))
  const save = useMutation({
    mutationFn: async () => {
      const noQuery = {} as never
      if (mode.kind === 'add') {
        const body = new FormData()
        for (const [key, value] of Object.entries(policyFields(values))) body.append(key, value)
        body.append('file', file as File)
        const { error, response } = await api.POST('/api/v1/policies', { params: { query: noQuery }, body: { file: '' }, bodySerializer: () => body })
        if (!response.ok) throw new Error(errorCode(error))
      } else if (mode.kind === 'replace') {
        const body = new FormData()
        body.append('version', String(mode.policy.version))
        body.append('file', file as File)
        const { error, response } = await api.POST('/api/v1/policies/{id}/file', {
          params: { path: { id: mode.policy.id }, query: noQuery },
          body: { file: '' },
          bodySerializer: () => body,
        })
        if (!response.ok) throw new Error(errorCode(error))
      } else {
        const form = new URLSearchParams()
        for (const [key, value] of Object.entries(policyFields(values))) form.append(key, value)
        form.append('version', String(mode.policy.version))
        const { error, response } = await api.PUT('/api/v1/policies/{id}', {
          params: { path: { id: mode.policy.id }, query: noQuery },
          body: {} as never,
          bodySerializer: () => form,
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        })
        if (!response.ok) throw new Error(errorCode(error))
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['policies'] })
      await queryClient.invalidateQueries({ queryKey: ['me', 'policies'] })
      toast.success(t('me.policies.saved'))
      close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const found = mode.kind === 'replace' ? null : policyProblem(values)
    setProblem(found ? t(found) : '')
    setFileError(needsFile && !file ? t('employees.docs.errors.fileMissing') : '')
    if (!found && (!needsFile || file)) save.mutate()
  }
  return (
    <form noValidate className="flex flex-col gap-5 px-4 pb-6" onSubmit={submit}>
      {mode.kind === 'replace' && <p className="text-sm font-medium">{mode.policy.title}</p>}
      {mode.kind !== 'replace' && (
        <>
          <Field label={`${t('me.policies.fieldTitle')} *`} maxLength={200} value={values.title} onChange={(e) => set('title', e.target.value)} />
          <TextareaField label={t('me.policies.fieldNote')} maxLength={500} value={values.note} onChange={(e) => set('note', e.target.value)} />
          <SelectField label={t('me.policies.fieldWho')} value={values.scopeType} onChange={(e) => setValues((v) => ({ ...v, scopeType: e.target.value as PolicyScope, scopeId: '' }))}>
            {SCOPES.map((s) => (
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
        </>
      )}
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
              const bad = picked ? fileProblem(picked) : null
              setFileError(bad ? t(bad) : '')
              setFile(bad ? null : picked)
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
      {(problem || save.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problem || t(`error.${save.error?.message}`, t('error.check'))}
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
