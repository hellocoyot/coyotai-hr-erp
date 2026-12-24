import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { today } from './employeeValues'
import {
  blankRecord,
  buildRecordSchema,
  fromRecord,
  type Kind,
  type PersonRecordView,
  RATINGS,
  type RecordFormValues,
  toRecordRequest,
} from './recordValues'

type Props = { employeeId: string; kind: Kind; entry?: PersonRecordView; close: () => void }

/** Add or change a disciplinary or performance entry. */
export function RecordForm({ employeeId, kind, entry, close }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const form = useForm<RecordFormValues>({
    resolver: zodResolver(buildRecordSchema(today())),
    defaultValues: entry ? fromRecord(entry) : blankRecord(today()),
  })
  const { register, formState } = form
  const err = (name: keyof RecordFormValues) => {
    const message = formState.errors[name]?.message as string | undefined
    return message ? t(message) : undefined
  }
  const save = useMutation({
    mutationFn: async (v: RecordFormValues) => {
      const body = toRecordRequest(kind, v, entry?.version)
      const { error, response } = entry
        ? await api.PUT('/api/v1/employees/{id}/records/{recordId}', { params: { path: { id: employeeId, recordId: entry.id } }, body })
        : await api.POST('/api/v1/employees/{id}/records/{kind}', { params: { path: { id: employeeId, kind } }, body })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'records'] })
      toast.success(t('employees.records.saved'))
      close()
    },
  })
  const performance = kind === 'PERFORMANCE'
  return (
    <form noValidate className="flex flex-col gap-5 px-5 pb-6" onSubmit={form.handleSubmit((v) => save.mutate(v))}>
      <Field label={`${t('employees.records.date')} *`} type="date" error={err('date')} {...register('date')} />
      <Field label={`${t('employees.records.titleField')} *`} maxLength={200} error={err('title')} {...register('title')} />
      {performance && <Field label={t('employees.records.period')} maxLength={100} error={err('reviewPeriod')} {...register('reviewPeriod')} />}
      {performance && (
        <SelectField label={t('employees.records.rating')} {...register('rating')}>
          <option value="" />
          {RATINGS.map((r) => (
            <option key={r} value={r}>
              {t(`employees.records.ratings.${r}`)}
            </option>
          ))}
        </SelectField>
      )}
      <TextareaField label={t(performance ? 'employees.records.comments' : 'employees.records.details')} maxLength={4000} error={err('details')} {...register('details')} />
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
