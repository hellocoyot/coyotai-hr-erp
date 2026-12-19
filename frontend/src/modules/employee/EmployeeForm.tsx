import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useMemo } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import {
  BLOOD_GROUPS,
  blankValues,
  buildSchema,
  type CustomFieldView,
  type EmployeeView,
  type FormValues,
  fromView,
  GENDERS,
  MARITAL_STATUSES,
  toRequest,
} from './employeeValues'
import { useCustomFields } from './useCustomFields'

type Props = {
  /** Present when changing someone; absent when adding. */
  employee?: EmployeeView
  /** May the person adding also send a sign-in invitation? */
  canInvite?: boolean
  close: () => void
  created?: (id: string) => void
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <fieldset className="flex flex-col gap-4">
      <legend className="mb-1 text-sm font-semibold text-muted-foreground">{title}</legend>
      {children}
    </fieldset>
  )
}

/** Add or change an employee. The same form for both; a few extras appear only when adding. */
export function EmployeeForm({ employee, canInvite, close, created }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const customFields = useCustomFields()
  const fields = useMemo(() => (customFields.data ?? []).filter((f) => f.active), [customFields.data])
  const form = useForm<FormValues>({
    resolver: zodResolver(buildSchema(fields)),
    defaultValues: employee ? fromView(employee) : blankValues,
  })
  const { register, formState } = form
  const say = (message?: string) => (message ? t(message) : undefined)
  const save = useMutation({
    mutationFn: async (values: FormValues) => {
      if (employee) {
        const { error, response } = await api.PUT('/api/v1/employees/{id}', {
          params: { path: { id: employee.id } },
          body: toRequest(values, fields, employee.version),
        })
        if (!response.ok) throw new Error(errorCode(error))
        return undefined
      }
      const { data, error, response } = await api.POST('/api/v1/employees', { body: toRequest(values, fields) })
      if (!response.ok || !data) throw new Error(errorCode(error))
      return data
    },
    onSuccess: async (result) => {
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      if (result) {
        toast.success(t('employees.added', { number: result.employeeNumber }))
        if (result.invitation === 'SENT') toast.success(t('employees.invitationSent'))
        if (result.invitation === 'ALREADY_MEMBER') toast.message(t('employees.invitationMember'))
        if (result.invitation === 'FAILED') toast.error(t('employees.invitationFailed'))
        created?.(result.id)
      } else {
        toast.success(t('employees.saved'))
      }
      close()
    },
  })

  const customInput = (field: CustomFieldView) => {
    const name = `custom.${field.id}` as const
    const error = say(formState.errors.custom?.[field.id]?.message)
    const label = field.required ? `${field.name} *` : field.name
    switch (field.type) {
      case 'DROPDOWN':
        return (
          <SelectField key={field.id} label={label} error={error} {...register(name)}>
            <option value="" />
            {field.choices.map((choice) => (
              <option key={choice} value={choice}>
                {choice}
              </option>
            ))}
          </SelectField>
        )
      case 'YES_NO':
        return (
          <SelectField key={field.id} label={label} error={error} {...register(name)}>
            <option value="" />
            <option value="true">{t('employees.yes')}</option>
            <option value="false">{t('employees.no')}</option>
          </SelectField>
        )
      case 'DATE':
        return <Field key={field.id} label={label} type="date" error={error} {...register(name)} />
      case 'NUMBER':
        return <Field key={field.id} label={label} inputMode="decimal" error={error} {...register(name)} />
      default:
        return <Field key={field.id} label={label} maxLength={500} error={error} {...register(name)} />
    }
  }

  const err = (name: keyof FormValues) => say(formState.errors[name]?.message as string | undefined)

  return (
    <form noValidate className="flex flex-col gap-6 px-4 pb-6" onSubmit={form.handleSubmit((values) => save.mutate(values))}>
      <Section title={t('employees.sections.basic')}>
        <Field label={`${t('employees.firstName')} *`} autoComplete="given-name" error={err('firstName')} {...register('firstName')} />
        <Field label={t('employees.middleName')} error={err('middleName')} {...register('middleName')} />
        <Field label={`${t('employees.lastName')} *`} autoComplete="family-name" error={err('lastName')} {...register('lastName')} />
        <Field label={`${t('employees.dateOfBirth')} *`} type="date" error={err('dateOfBirth')} {...register('dateOfBirth')} />
        <SelectField label={`${t('employees.gender.label')} *`} error={err('gender')} {...register('gender')}>
          <option value="" />
          {GENDERS.map((g) => (
            <option key={g} value={g}>
              {t(`employees.gender.${g}`)}
            </option>
          ))}
        </SelectField>
        <SelectField label={t('employees.marital.label')} {...register('maritalStatus')}>
          <option value="" />
          {MARITAL_STATUSES.map((m) => (
            <option key={m} value={m}>
              {t(`employees.marital.${m}`)}
            </option>
          ))}
        </SelectField>
        <SelectField label={t('employees.bloodGroup')} {...register('bloodGroup')}>
          <option value="" />
          {BLOOD_GROUPS.map((b) => (
            <option key={b} value={b}>
              {b}
            </option>
          ))}
        </SelectField>
        <Field label={t('employees.nationality')} error={err('nationality')} {...register('nationality')} />
      </Section>

      <Section title={t('employees.sections.contact')}>
        <Field label={`${t('employees.contactNumber')} *`} type="tel" autoComplete="tel" error={err('contactNumber')} {...register('contactNumber')} />
        <Field label={t('employees.workEmail')} type="email" error={err('workEmail')} {...register('workEmail')} />
        <Field label={t('employees.personalEmail')} type="email" error={err('personalEmail')} {...register('personalEmail')} />
        {!employee && canInvite && (
          <label className="flex items-start gap-2 text-sm">
            <input type="checkbox" className="mt-1 size-4" {...register('sendInvitation')} />
            <span>
              {t('employees.sendInvitation')}
              <span className="block text-muted-foreground">{t('employees.sendInvitationHint')}</span>
            </span>
          </label>
        )}
      </Section>

      <Section title={t('employees.sections.addresses')}>
        <TextareaField label={t('employees.residentialAddress')} maxLength={500} error={err('residentialAddress')} {...register('residentialAddress')} />
        <TextareaField label={t('employees.permanentAddress')} maxLength={500} error={err('permanentAddress')} {...register('permanentAddress')} />
      </Section>

      <Section title={t('employees.sections.emergency')}>
        <Field label={t('employees.emergencyName')} {...register('emergencyContactName')} />
        <Field label={t('employees.emergencyRelationship')} {...register('emergencyContactRelationship')} />
        <Field label={t('employees.emergencyPhone')} type="tel" error={err('emergencyContactPhone')} {...register('emergencyContactPhone')} />
      </Section>

      {fields.length > 0 && <Section title={t('employees.sections.custom')}>{fields.map(customInput)}</Section>}

      {save.isError && (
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
