import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { BLOOD_GROUPS, MARITAL_STATUSES } from '../employee/employeeValues'
import { CHANGE_FIELDS, type ChangeField, changedOnly, fieldProblem } from './changeValues'

const ADDRESSES: ChangeField[] = ['RESIDENTIAL_ADDRESS', 'PERMANENT_ADDRESS']
const LABEL: Record<ChangeField, string> = {
  CONTACT_NUMBER: 'employees.contactNumber',
  PERSONAL_EMAIL: 'employees.personalEmail',
  RESIDENTIAL_ADDRESS: 'employees.residentialAddress',
  PERMANENT_ADDRESS: 'employees.permanentAddress',
  EMERGENCY_CONTACT_NAME: 'employees.emergencyName',
  EMERGENCY_CONTACT_RELATIONSHIP: 'employees.emergencyRelationship',
  EMERGENCY_CONTACT_PHONE: 'employees.emergencyPhone',
  MARITAL_STATUS: 'employees.marital.label',
  BLOOD_GROUP: 'employees.bloodGroup',
}

const GROUPS: { title: string; fields: ChangeField[] }[] = [
  { title: 'employees.sections.contact', fields: ['CONTACT_NUMBER', 'PERSONAL_EMAIL'] },
  { title: 'employees.sections.addresses', fields: ['RESIDENTIAL_ADDRESS', 'PERMANENT_ADDRESS'] },
  { title: 'employees.sections.emergency', fields: ['EMERGENCY_CONTACT_NAME', 'EMERGENCY_CONTACT_RELATIONSHIP', 'EMERGENCY_CONTACT_PHONE'] },
  { title: 'employees.sections.basic', fields: ['MARITAL_STATUS', 'BLOOD_GROUP'] },
]

/** The details an employee may ask HR to change. Only what really changed is sent; HR approves it. */
export function ChangeRequestForm({ current, close }: { current: Record<string, string>; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Record<string, string>>({ ...current })
  const [problems, setProblems] = useState<Record<string, string>>({})
  const form = useRef<HTMLFormElement>(null)
  // The form is longer than the screen: go to the first field that is wrong, or its message would stay out of sight.
  useEffect(() => {
    form.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
  }, [problems])
  const set = (field: ChangeField, value: string) => setValues((v) => ({ ...v, [field]: value }))
  const send = useMutation({
    mutationFn: async (changes: Record<string, string>) => {
      const { error, response } = await api.POST('/api/v1/me/changes', { body: { changes } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      toast.success(t('me.profile.change.sent'))
      await queryClient.invalidateQueries({ queryKey: ['me'] })
      await queryClient.invalidateQueries({ queryKey: ['approvals'] })
      close()
    },
  })
  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const changes = changedOnly(current, values)
    const found: Record<string, string> = {}
    for (const field of CHANGE_FIELDS) {
      const problem = field in changes ? fieldProblem(field, changes[field]) : null
      if (problem) found[field] = t(problem)
    }
    setProblems(found)
    if (Object.keys(changes).length === 0) {
      setProblems({ none: t('error.selfservice.no-change') })
      return
    }
    if (Object.keys(found).length === 0) send.mutate(changes)
  }
  return (
    <form ref={form} noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={submit}>
      <p className="text-sm text-muted-foreground">{t('me.profile.change.about')}</p>
      {GROUPS.map(({ title, fields }) => (
        <fieldset key={title} className="flex min-w-0 flex-col gap-4 border-t pt-5">
          <legend className="sr-only">{t(title)}</legend>
          <h3 aria-hidden className="font-semibold">
            {t(title)}
          </h3>
          {fields.map((field) => {
            const label = t(LABEL[field])
            const error = problems[field]
            if (field === 'MARITAL_STATUS') {
              return (
                <SelectField key={field} label={label} error={error} value={values[field] ?? ''} onChange={(e) => set(field, e.target.value)}>
                  <option value="" />
                  {MARITAL_STATUSES.map((m) => (
                    <option key={m} value={m}>
                      {t(`employees.marital.${m}`)}
                    </option>
                  ))}
                </SelectField>
              )
            }
            if (field === 'BLOOD_GROUP') {
              return (
                <SelectField key={field} label={label} error={error} value={values[field] ?? ''} onChange={(e) => set(field, e.target.value)}>
                  <option value="" />
                  {BLOOD_GROUPS.map((b) => (
                    <option key={b} value={b}>
                      {b}
                    </option>
                  ))}
                </SelectField>
              )
            }
            if (ADDRESSES.includes(field)) {
              return <TextareaField key={field} label={label} maxLength={500} error={error} value={values[field] ?? ''} onChange={(e) => set(field, e.target.value)} />
            }
            return <Field key={field} label={label} maxLength={field === 'PERSONAL_EMAIL' ? 254 : 200} error={error} value={values[field] ?? ''} onChange={(e) => set(field, e.target.value)} />
          })}
        </fieldset>
      ))}
      {(problems.none || send.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {problems.none ?? t(`error.${send.error?.message}`, t('error.check'))}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={send.isPending}>{t('me.profile.change.send')}</Button>
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
