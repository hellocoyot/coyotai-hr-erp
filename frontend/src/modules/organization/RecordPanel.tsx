import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useId, useState } from 'react'
import { type UseFormReturn, useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { useCan } from '../tenancy/useCompanies'

export type FieldSpec = {
  name: string
  label: string
  type?: 'text' | 'number' | 'textarea' | 'select'
  options?: { value: string; label: string }[]
  required?: boolean
}

export type FormValues = Record<string, string>

export type Item = { id: string; version: number; active: boolean; name: string }

type Result = { error?: unknown; response: Response }

type Props<T extends Item> = {
  resource: string
  list: () => Promise<{ data?: { items: T[] } }>
  save: (item: T | null, values: FormValues) => Promise<Result>
  setActive: (id: string, active: boolean) => Promise<Result>
  fields: (values: FormValues, editing: T | null) => FieldSpec[]
  blank: FormValues
  toForm: (item: T) => FormValues
  describe?: (item: T) => string
  /** Who may add and change; others only see the list. */
  permission?: string
  /** Extra inputs that are not simple fields, such as weekly offs. */
  extra?: (form: UseFormReturn<FormValues>) => ReactNode
}

const box = 'rounded-md border border-gray-300 bg-white px-3 py-2 text-base focus:outline-2 focus:outline-teal-600'

async function ensureOk(result: Promise<Result>) {
  const { error, response } = await result
  if (!response.ok) throw new Error(errorCode(error))
}

/** A list with add, change and switch off, shared by every part of the company structure. */
export function RecordPanel<T extends Item>(props: Props<T>) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<T | 'new' | null>(null)
  const canChange = useCan(props.permission ?? 'organization.edit')
  const items = useQuery({
    queryKey: ['organization', props.resource],
    queryFn: async () => {
      const { data } = await props.list()
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const toggle = useMutation({
    mutationFn: (item: T) => ensureOk(props.setActive(item.id, !item.active)),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['organization', props.resource] }),
  })

  if (items.isPending) return <p>{t('app.loading')}</p>
  if (items.isError) return <p role="alert">{t('error.unknown')}</p>
  if (editing) {
    return <RecordForm {...props} item={editing === 'new' ? null : editing} close={() => setEditing(null)} />
  }
  return (
    <div className="flex flex-col gap-3">
      {canChange && (
        <button
          type="button"
          className="rounded-md bg-teal-700 px-4 py-2 font-medium text-white"
          onClick={() => setEditing('new')}
        >
          {t('setup.add')}
        </button>
      )}
      {items.data.length === 0 && <p className="text-center text-gray-600">{t('setup.empty')}</p>}
      {toggle.isError && (
        <p role="alert" className="text-sm text-red-700">
          {t('error.unknown')}
        </p>
      )}
      <ul className="divide-y divide-gray-200">
        {items.data.map((item) => (
          <li key={item.id} className="flex items-center justify-between gap-3 py-3">
            <div className={item.active ? '' : 'text-gray-400'}>
              <p className="font-medium break-words">{item.name}</p>
              <p className="text-sm">
                {[props.describe?.(item), item.active ? '' : t('setup.off')].filter(Boolean).join(' · ')}
              </p>
            </div>
            <div className={`shrink-0 gap-3 text-sm text-teal-700 ${canChange ? 'flex' : 'hidden'}`}>
              <button type="button" className="underline" onClick={() => setEditing(item)}>
                {t('setup.edit')}
              </button>
              <button type="button" className="underline" onClick={() => toggle.mutate(item)}>
                {t(item.active ? 'setup.switchOff' : 'setup.switchOn')}
              </button>
            </div>
          </li>
        ))}
      </ul>
    </div>
  )
}

function RecordForm<T extends Item>(props: Props<T> & { item: T | null; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const id = useId()
  const form = useForm<FormValues>({ defaultValues: props.item ? props.toForm(props.item) : props.blank })
  const save = useMutation({
    mutationFn: (values: FormValues) => ensureOk(props.save(props.item, values)),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['organization', props.resource] })
      props.close()
    },
  })
  const values = useWatch({ control: form.control }) as FormValues
  const fields = props.fields(values, props.item)

  return (
    <form noValidate className="flex flex-col gap-4" onSubmit={form.handleSubmit((values) => save.mutate(values))}>
      {fields.map((field) => {
        const error = form.formState.errors[field.name] ? t('fields.required') : undefined
        const registered = form.register(field.name, { required: field.required })
        if (field.type === 'select' || field.type === 'textarea') {
          return (
            <div key={field.name} className="flex flex-col gap-1">
              <label htmlFor={`${id}-${field.name}`} className="text-sm font-medium">
                {field.label}
              </label>
              {field.type === 'textarea' ? (
                <textarea id={`${id}-${field.name}`} rows={3} maxLength={500} className={box} {...registered} />
              ) : (
                <select id={`${id}-${field.name}`} className={box} {...registered}>
                  {field.options?.map((option) => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              )}
              {error && <span className="text-sm text-red-700">{error}</span>}
            </div>
          )
        }
        return (
          <Field
            key={field.name}
            label={field.label}
            inputMode={field.type === 'number' ? 'decimal' : undefined}
            error={error}
            {...registered}
          />
        )
      })}
      {props.extra?.(form)}
      {save.isError && (
        <p role="alert" className="text-sm text-red-700">
          {t(`error.${save.error.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
      <button type="button" className="text-teal-700 underline" onClick={props.close}>
        {t('setup.cancel')}
      </button>
    </form>
  )
}
