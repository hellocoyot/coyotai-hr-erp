import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button as PlainButton } from '@/components/ui/button'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, SelectField } from '../../components/Form'
import { useSettled } from '../../components/useSettled'
import { ExtraFields } from './ExtraFields'
import { blankExtras, buildExtrasSchema, cleanExtras, KINDS, type Kind, letterError, MOST_AT_ONCE } from './letterValues'
import { useLetterTemplates } from './useLetterTemplates'

type Result = components['schemas']['BulkLetterResult']

/** The same letter for several people: pick the kind, tick the people, make them all, and see who failed and why. */
export function BulkLetters({ close }: { close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const templates = useLetterTemplates()
  const [kind, setKind] = useState<Kind>('APPRECIATION')
  const [values, setValues] = useState<Record<string, string>>({})
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [email, setEmail] = useState(false)
  const [search, setSearch] = useState('')
  const wanted = useSettled(search.trim())
  const [picked, setPicked] = useState<Record<string, string>>({})
  const [problem, setProblem] = useState('')
  const [results, setResults] = useState<Result[]>()
  const extras = templates.data?.find((x) => x.kind === kind)?.extras ?? []
  const people = useQuery({
    queryKey: ['letters', 'people', wanted],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: wanted || undefined, size: 100 } } })
      if (!data) throw new Error('unavailable')
      return data
    },
    placeholderData: keepPreviousData,
  })
  const ids = Object.keys(picked)
  const toggle = (id: string, name: string) =>
    setPicked((p) => {
      const next = { ...p }
      if (id in next) delete next[id]
      else next[id] = name
      return next
    })
  const make = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/letters/bulk', {
        body: { kind, employeeIds: ids, extras: cleanExtras(values), email },
      })
      if (!response.ok || !data) throw letterError(error)
      return data
    },
    onSuccess: async (done) => {
      setResults(done)
      await queryClient.invalidateQueries({ queryKey: ['letters'] })
    },
    onError: (error: { code: string; field?: string }) => setProblem(t(`error.${error.code}`, { field: error.field, defaultValue: t('error.unknown') })),
  })
  const submit = () => {
    const found = buildExtrasSchema(extras).safeParse({ ...blankExtras(extras), ...values })
    const next: Record<string, string> = {}
    if (!found.success) for (const issue of found.error.issues) next[String(issue.path[0])] = t(issue.message)
    setErrors(next)
    setProblem(ids.length === 0 ? t('error.letter.bulk-empty') : ids.length > MOST_AT_ONCE ? t('error.letter.bulk-limit') : '')
    if (found.success && ids.length > 0 && ids.length <= MOST_AT_ONCE) make.mutate()
  }

  if (results) {
    const failed = results.filter((r) => !r.ok)
    return (
      <div className="flex flex-col gap-4 px-5 pb-6">
        <p className="font-medium">{t('letters.bulkDone', { made: results.length - failed.length, failed: failed.length })}</p>
        <ul className="flex flex-col gap-1.5 text-sm">
          {results.map((r) => (
            <li key={r.employeeId} className={r.ok ? '' : 'text-destructive'}>
              {r.employeeName ?? picked[r.employeeId] ?? r.employeeId}:{' '}
              {r.ok ? r.reference : t(`error.${r.code}`, { field: r.field && t(`letters.extra.${r.field}`, r.field), defaultValue: t('error.unknown') })}
            </li>
          ))}
        </ul>
        <PlainButton onClick={close}>{t('letters.close')}</PlainButton>
      </div>
    )
  }
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        submit()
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
      <fieldset className="flex flex-col gap-2">
        <legend className="mb-1 text-sm font-medium">{t('letters.people', { count: ids.length, most: MOST_AT_ONCE })}</legend>
        <Field label={t('employees.search')} type="search" value={search} onChange={(event) => setSearch(event.target.value)} />
        {people.isPending && <p className="text-sm text-muted-foreground">{t('app.loading')}</p>}
        {people.isError && <p role="alert" className="text-sm text-destructive">{t('error.unknown')}</p>}
        {people.isSuccess && people.data.items.length === 0 && <p className="text-sm text-muted-foreground">{t('employees.noMatch')}</p>}
        <ul className="max-h-64 overflow-y-auto rounded-lg border empty:hidden">
          {(people.data?.items ?? []).map((p) => (
            <li key={p.id}>
              <label className="flex items-center gap-2 px-3 py-2 text-sm hover:bg-muted">
                <input type="checkbox" checked={p.id in picked} onChange={() => toggle(p.id, p.name)} />
                <span className="min-w-0 break-words">
                  {p.name} <span className="text-muted-foreground">({p.employeeNumber})</span>
                </span>
              </label>
            </li>
          ))}
        </ul>
        <div className="flex gap-2">
          <PlainButton type="button" variant="outline" size="sm" onClick={() => setPicked((p) => ({ ...p, ...Object.fromEntries((people.data?.items ?? []).map((x) => [x.id, x.name])) }))}>
            {t('letters.pickShown')}
          </PlainButton>
          <PlainButton type="button" variant="ghost" size="sm" onClick={() => setPicked({})}>
            {t('letters.clearPicked')}
          </PlainButton>
        </div>
      </fieldset>
      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={email} onChange={(event) => setEmail(event.target.checked)} />
        {t('letters.emailIt')}
      </label>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={make.isPending}>{t('letters.makeMany', { count: ids.length })}</Button>
        <PlainButton type="button" variant="ghost" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
