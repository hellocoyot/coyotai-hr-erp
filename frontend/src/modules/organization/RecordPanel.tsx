import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Layers, Plus } from 'lucide-react'
import type { ReactNode } from 'react'
import { useContext, useState } from 'react'
import { type UseFormReturn, useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { errorCode } from '../../api/client'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { PageIcon } from '../../components/pageIcon'
import { useCan } from '../tenancy/useCompanies'
import { EmptyState } from '../../components/EmptyState'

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
  title: string
  description?: string
  list: () => Promise<{ data?: { items: T[] } }>
  save: (item: T | null, values: FormValues) => Promise<Result>
  setActive: (id: string, active: boolean) => Promise<Result>
  fields: (values: FormValues, editing: T | null) => FieldSpec[]
  blank: FormValues
  toForm: (item: T) => FormValues
  describe?: (item: T) => ReactNode
  /** The lines under a name are long: on a phone the buttons go below them. */
  roomy?: boolean
  /** Who may add and change; others only see the list. */
  permission?: string
  /** Allows changes regardless of company permissions (the platform area). */
  allow?: boolean
  /** Shown between the heading and the list. */
  intro?: ReactNode
  /** Extra buttons next to the add button, such as import and export. */
  tools?: ReactNode
  /** Text of the add button, and the message for an empty list. */
  addLabel?: string
  /** A heading above the list, shown only when there is something to list. */
  listTitle?: string
  emptyText?: string
  /** Extra inputs that are not simple fields, such as weekly offs. */
  extra?: (form: UseFormReturn<FormValues>, editing: T | null) => ReactNode
}

async function ensureOk(result: Promise<Result>) {
  const { error, response } = await result
  if (!response.ok) throw new Error(errorCode(error))
}

/** A page with a list, add, change and switch off, shared by every part of the company structure. */
export function RecordPanel<T extends Item>(props: Props<T>) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const icon = useContext(PageIcon) ?? Layers
  // The form stays mounted while the panel slides away, so it never flashes empty.
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<{ item: T | null; opened: number }>({ item: null, opened: 0 })
  const permitted = useCan(props.permission ?? 'organization.edit')
  const canChange = props.allow ?? permitted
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
    onSuccess: (_, item) => toast.success(t(item.active ? 'setup.switchedOff' : 'setup.switchedOn', { name: item.name })),
    onError: () => toast.error(t('error.unknown')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['organization', props.resource] }),
  })
  const show = (item: T | null) => {
    setEditing((previous) => ({ item, opened: previous.opened + 1 }))
    setOpen(true)
  }

  return (
    <>
      <PageHeader
        title={props.title}
        description={props.description}
        action={
          <div className="flex flex-wrap gap-2">
            {props.tools}
            {canChange && (
              <PlainButton className="max-sm:order-first" onClick={() => show(null)}>
                <Plus />
                {props.addLabel ?? t('setup.add')}
              </PlainButton>
            )}
          </div>
        }
      />
      {props.intro}
      {items.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-14 w-full" />
          ))}
        </div>
      )}
      {items.isError && <p role="alert">{t('error.unknown')}</p>}
      {items.isSuccess && items.data.length === 0 && props.emptyText && (
        <EmptyState>{props.emptyText}</EmptyState>
      )}
      {items.isSuccess && items.data.length > 0 && props.listTitle && (
        <h2 className="-mb-2 text-[1.0625rem] leading-snug font-semibold">{props.listTitle}</h2>
      )}
      {items.isSuccess && (items.data.length > 0 || !props.emptyText) && (
        <ListCard label={props.listTitle ?? props.title}>
          {items.data.length === 0 && <li className="p-8 text-center text-muted-foreground">{t('setup.empty')}</li>}
          {items.data.map((item) => (
            <ListRow
              key={item.id}
              compact={!props.roomy}
              icon={icon}
              title={item.name}
              off={!item.active}
              badges={!item.active && <Badge variant="outline">{t('setup.off')}</Badge>}
              actions={
                canChange && (
                  <>
                    <PlainButton variant="outline" size="sm" onClick={() => show(item)}>
                      {t('setup.edit')}
                    </PlainButton>
                    <PlainButton variant="ghost" size="sm" className="text-muted-foreground" disabled={toggle.isPending} onClick={() => toggle.mutate(item)}>
                      {t(item.active ? 'setup.switchOff' : 'setup.switchOn')}
                    </PlainButton>
                  </>
                )
              }
            >
              {props.describe?.(item) && <p className="text-muted-foreground">{props.describe(item)}</p>}
            </ListRow>
          ))}
        </ListCard>
      )}

      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{editing.item ? t('setup.changeTitle', { name: editing.item.name }) : t('setup.new')}</SheetTitle>
          </SheetHeader>
          <RecordForm key={editing.opened} {...props} item={editing.item} close={() => setOpen(false)} />
        </SheetContent>
      </Sheet>
    </>
  )
}

function RecordForm<T extends Item>(props: Props<T> & { item: T | null; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const form = useForm<FormValues>({ defaultValues: props.item ? props.toForm(props.item) : props.blank })
  const save = useMutation({
    mutationFn: (values: FormValues) => ensureOk(props.save(props.item, values)),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['organization', props.resource] })
      toast.success(t('setup.saved'))
      props.close()
    },
  })
  const values = useWatch({ control: form.control }) as FormValues
  const fields = props.fields(values, props.item)

  return (
    <form
      noValidate
      className="flex flex-col gap-4 px-5 pb-6"
      onSubmit={form.handleSubmit((values) => save.mutate(values))}
    >
      {fields.map((field) => {
        const error = form.formState.errors[field.name] ? t('fields.required') : undefined
        const registered = form.register(field.name, { required: field.required })
        if (field.type === 'textarea') {
          return <TextareaField key={field.name} label={field.label} error={error} maxLength={500} {...registered} />
        }
        if (field.type === 'select') {
          return (
            <SelectField key={field.name} label={field.label} error={error} {...registered}>
              {field.options?.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </SelectField>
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
      {props.extra?.(form, props.item)}
      {/* Stays in sight, however long the form is. */}
      <div className="sticky bottom-0 z-10 -mx-5 -mb-6 flex flex-col gap-2 border-t bg-background px-5 py-4">
        {save.isError && (
          <p role="alert" className="text-sm text-destructive">
            {t(`error.${save.error.message}`, t('error.check'))}
          </p>
        )}
        <div className="grid grid-cols-2 gap-2">
          <PlainButton type="button" variant="outline" size="lg" onClick={props.close}>
            {t('setup.cancel')}
          </PlainButton>
          <Button busy={save.isPending}>{t('setup.save')}</Button>
        </div>
      </div>
    </form>
  )
}
