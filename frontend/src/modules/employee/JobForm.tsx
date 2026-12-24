import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { ManagerPicker } from './ManagerPicker'
import {
  blankJob,
  buildJobSchema,
  confirmationFrom,
  fromJob,
  type JobDetails,
  type JobFormValues,
  STATUSES,
  toJobRequest,
} from './jobValues'
import { today } from './employeeValues'
import { useJobChoices } from './useJobChoices'

type Props = { employeeId: string; details?: JobDetails; close: () => void }

/** Change a person's job. "Effective from" decides the day the new details start to apply. */
export function JobForm({ employeeId, details, close }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const choices = useJobChoices()
  const day = today()
  const first = !details?.current && !details?.upcoming
  const form = useForm<JobFormValues>({
    resolver: zodResolver(buildJobSchema(day)),
    defaultValues: details ? fromJob(details, day) : blankJob(day),
  })
  const { register, formState, setValue } = form
  const say = (message?: string) => (message ? t(message) : undefined)
  const err = (name: keyof JobFormValues) => say(formState.errors[name]?.message as string | undefined)
  const values = useWatch({ control: form.control }) as JobFormValues
  const save = useMutation({
    mutationFn: async (v: JobFormValues) => {
      const { error, response } = await api.POST('/api/v1/employees/{id}/job', {
        params: { path: { id: employeeId } },
        body: toJobRequest(v),
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      toast.success(t('employees.job.saved'))
      close()
    },
  })

  if (choices.isPending) return <p className="px-4">{t('app.loading')}</p>
  if (choices.isError) return <p role="alert" className="px-4">{t('employees.job.noChoices')}</p>
  const c = choices.data
  const branch = c.branches.find((b) => b.id === values.locationId)
  const entity = c.legalEntities.find((e) => e.id === branch?.legalEntityId)
  // Switched-off entries cannot be newly chosen, but the one the job already uses stays in the list.
  const options = <T extends { id: string; name: string; active: boolean }>(items: T[], current: string) =>
    items.filter((i) => i.active || i.id === current).map((i) => (
      <option key={i.id} value={i.id}>
        {i.name}
      </option>
    ))
  const past = values.effectiveFrom !== '' && values.effectiveFrom < day && !first
  const months = values.probationMonths.trim() === '' ? undefined : Number(values.probationMonths)
  const worked = months === undefined ? '' : confirmationFrom(values.dateOfJoining, months)

  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={form.handleSubmit((v) => save.mutate(v))}>
      <Field label={`${t('employees.job.dateOfJoining')} *`} type="date" error={err('dateOfJoining')} {...register('dateOfJoining')} />
      <Field label={`${t('employees.job.effectiveFrom')} *`} type="date" error={err('effectiveFrom')} {...register('effectiveFrom')} />
      <p className="-mt-3 text-sm text-muted-foreground">{t(first ? 'employees.job.effectiveFirstHint' : 'employees.job.effectiveHint')}</p>
      {past && <p role="status" className="-mt-3 text-sm font-medium text-amber-700">{t('employees.job.pastWarning')}</p>}

      <SelectField label={`${t('employees.job.designation')} *`} error={err('designationId')} {...register('designationId')}>
        <option value="" />
        {options(c.designations, values.designationId)}
      </SelectField>
      <SelectField label={`${t('employees.job.department')} *`} error={err('departmentId')} {...register('departmentId')}>
        <option value="" />
        {options(c.departments, values.departmentId)}
      </SelectField>
      <SelectField label={`${t('employees.job.branch')} *`} error={err('locationId')} {...register('locationId')}>
        <option value="" />
        {options(c.branches, values.locationId)}
      </SelectField>
      <p className="-mt-3 text-sm text-muted-foreground">
        {entity ? t('employees.job.legalEntityIs', { name: entity.name }) : t('employees.job.legalEntityHint')}
      </p>
      <SelectField label={`${t('employees.job.employmentType')} *`} error={err('employmentTypeId')} {...register('employmentTypeId')}>
        <option value="" />
        {options(c.employmentTypes, values.employmentTypeId)}
      </SelectField>
      <SelectField label={`${t('employees.job.status')} *`} error={err('employmentStatus')} {...register('employmentStatus')}>
        {STATUSES.map((s) => (
          <option key={s} value={s}>
            {t(`employees.job.statuses.${s}`)}
          </option>
        ))}
      </SelectField>
      <SelectField label={t('employees.job.category')} {...register('categoryId')}>
        <option value="" />
        {options(c.categories, values.categoryId)}
      </SelectField>
      <SelectField label={t('employees.job.grade')} {...register('gradeId')}>
        <option value="" />
        {options(c.grades, values.gradeId)}
      </SelectField>
      <Controller
        control={form.control}
        name="reportingManagerId"
        render={({ field }) => (
          <ManagerPicker
            employeeId={employeeId}
            value={field.value}
            currentLabel={details?.current?.reportingManager?.name ?? details?.upcoming?.reportingManager?.name}
            onChange={field.onChange}
          />
        )}
      />

      <Field label={t('employees.job.probationMonths')} inputMode="numeric" error={err('probationMonths')} {...register('probationMonths')} />
      <Field label={t('employees.job.confirmationDate')} type="date" error={err('confirmationDate')} {...register('confirmationDate')} />
      {worked && values.confirmationDate === '' && (
        <p className="-mt-3 flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          {t('employees.job.confirmationWorked', { date: worked })}
          <PlainButton type="button" variant="outline" size="sm" onClick={() => setValue('confirmationDate', worked)}>
            {t('employees.job.useIt')}
          </PlainButton>
        </p>
      )}
      <Field label={t('employees.job.contractEnd')} type="date" error={err('contractEndDate')} {...register('contractEndDate')} />
      <Field label={t('employees.job.noticeDays')} inputMode="numeric" error={err('noticePeriodDays')} {...register('noticePeriodDays')} />

      <Field label={t('employees.history.reason')} error={err('reason')} {...register('reason')} />
      <p className="-mt-3 text-sm text-muted-foreground">{t('employees.history.reasonHint')}</p>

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
