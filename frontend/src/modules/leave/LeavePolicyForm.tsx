import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { useJobChoices } from '../employee/useJobChoices'
import { type Audience, EVERYONE, type LeavePolicy, type LeaveSettings, Refused, refusedText } from './leaveValues'

type Start = 'TEMPLATE' | 'COPY' | 'EMPTY'
type Props = {
  /** The policy to change; none to add one. */
  policy?: LeavePolicy
  /** Adding: start as a copy of this one. */
  copyOf?: LeavePolicy
  /** Adding: the legal company chosen first. */
  legalEntityId?: string
  settings: LeaveSettings[]
  policies: LeavePolicy[]
  close: (createdId?: string) => void
}

/** Add a policy, or change the name of one, who it is for, and whether it is on. */
export function LeavePolicyForm({ policy, copyOf, legalEntityId, settings, policies, close }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [entity, setEntity] = useState(policy?.legalEntityId ?? copyOf?.legalEntityId ?? legalEntityId ?? settings[0]?.legalEntityId ?? '')
  const own = settings.find((s) => s.legalEntityId === entity)
  const [name, setName] = useState(policy?.name ?? '')
  const [active, setActive] = useState(policy?.active ?? true)
  const [chosenStart, setChosenStart] = useState<Start | undefined>(copyOf ? 'COPY' : undefined)
  const starts: Start[] = [...(own?.hasTemplate ? (['TEMPLATE'] as const) : []), ...(policies.length > 0 ? (['COPY'] as const) : []), 'EMPTY']
  const start = chosenStart && starts.includes(chosenStart) ? chosenStart : starts[0]
  const [copyFrom, setCopyFrom] = useState(copyOf?.id ?? policies[0]?.id ?? '')
  const [who, setWho] = useState<Audience>(policy?.people ?? copyOf?.people ?? EVERYONE)
  // The first policy of a legal company normally covers the running leave year, as far as its months are not locked.
  const [typedFrom, setTypedFrom] = useState<string>()
  const validFrom = typedFrom ?? (!policy && own?.noPolicies ? own.openFrom : '')
  const save = useMutation({
    mutationFn: async () => {
      if (policy) {
        const { error, response } = await api.PUT('/api/v1/leave-policies/{id}', {
          params: { path: { id: policy.id } },
          body: { name: name.trim(), active, people: who, validFrom: validFrom || undefined, version: policy.version },
        })
        if (!response.ok) throw new Refused(error)
        return undefined
      }
      const { data, error } = await api.POST('/api/v1/leave-policies', {
        body: { name: name.trim(), legalEntityId: entity, start, copyFrom: start === 'COPY' ? copyFrom : undefined, people: who, validFrom: validFrom || undefined },
      })
      if (!data) throw new Refused(error)
      return data.id
    },
    onSuccess: async (id) => {
      await queryClient.invalidateQueries({ queryKey: ['leave'] })
      toast.success(t('setup.saved'))
      close(id)
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-4 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <Field label={`${t('setup.name')} *`} maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
      {!policy && (
        <>
          <SelectField
            label={t('setup.branch.legalCompany')}
            value={entity}
            onChange={(e) => {
              setEntity(e.target.value)
              setWho((w) => ({ ...w, branchIds: [] })) // the branches of the other legal company do not fit
            }}
          >
            {settings.map((s) => (
              <option key={s.legalEntityId} value={s.legalEntityId}>
                {s.legalEntityName}
              </option>
            ))}
          </SelectField>
          <fieldset className="flex flex-col gap-3">
            <legend className="mb-2 text-sm font-medium">{t('leave.policy.startFrom')}</legend>
            {starts.map((s) => (
              <label key={s} className="flex items-start gap-2 text-sm">
                <input type="radio" name="start" className="mt-0.5 size-4 shrink-0" checked={start === s} onChange={() => setChosenStart(s)} />
                <span>
                  {t(`leave.policy.start.${s}`)}
                  <span className="block text-muted-foreground">{t(`leave.policy.startHint.${s}`)}</span>
                </span>
              </label>
            ))}
          </fieldset>
          {start === 'COPY' && (
            <SelectField label={t('leave.policy.copyFrom')} value={copyFrom} onChange={(e) => setCopyFrom(e.target.value)}>
              {policies.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </SelectField>
          )}
        </>
      )}
      <WhoFor entity={entity} who={who} change={setWho} />
      {policy && (
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-0.5 size-4 shrink-0" checked={active} onChange={(e) => setActive(e.target.checked)} />
          <span>
            {t('leave.policy.active')}
            <span className="block text-muted-foreground">{t('leave.policy.activeHint')}</span>
          </span>
        </label>
      )}
      <div className="flex flex-col gap-1">
        <Field label={t(policy ? 'time.countsFrom' : 'leave.policy.from')} type="date" value={validFrom} onChange={(e) => setTypedFrom(e.target.value)} />
        <p className="text-sm text-muted-foreground">{t(policy ? 'leave.policy.changeHint' : 'leave.policy.fromHint')}</p>
      </div>
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {refusedText(t, save.error)}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </form>
  )
}

/** Everyone, or only the ticked branches, employment types, categories and grades. */
function WhoFor({ entity, who, change }: { entity: string; who: Audience; change: (who: Audience) => void }) {
  const { t } = useTranslation()
  const choices = useJobChoices()
  const lists: { key: keyof Audience; items: { id: string; name: string; active: boolean }[] }[] = [
    { key: 'branchIds', items: (choices.data?.branches ?? []).filter((b) => b.legalEntityId === entity) },
    { key: 'employmentTypeIds', items: choices.data?.employmentTypes ?? [] },
    { key: 'categoryIds', items: choices.data?.categories ?? [] },
    { key: 'gradeIds', items: choices.data?.grades ?? [] },
  ]
  return (
    <fieldset className="flex flex-col gap-3">
      <legend className="text-sm font-medium">{t('leave.policy.who')}</legend>
      <p className="text-sm text-muted-foreground">{t('leave.policy.whoHint')}</p>
      {choices.isError && <p role="alert">{t('error.unknown')}</p>}
      {lists.map(({ key, items }) => {
        const shown = items.filter((i) => i.active || who[key].includes(i.id))
        if (shown.length === 0) return null
        return (
          <PickList
            key={key}
            title={t(`leave.policy.list.${key}`)}
            items={shown}
            chosen={who[key]}
            change={(ids) => change({ ...who, [key]: ids })}
          />
        )
      })}
    </fieldset>
  )
}

/** A list that opens on a tap (already open when something is chosen), with a tick box for each item. */
function PickList({ title, items, chosen, change }: { title: string; items: { id: string; name: string }[]; chosen: string[]; change: (ids: string[]) => void }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(chosen.length > 0)
  return (
    <details className="rounded-md border px-3 py-2" open={open} onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="cursor-pointer text-sm">
        {title}: <span className="text-muted-foreground">{chosen.length === 0 ? t('leave.history.all') : t('leave.policy.chosen', { number: chosen.length })}</span>
      </summary>
      <div className="flex flex-col gap-2 pt-3">
        {items.map((i) => (
          <label key={i.id} className="flex items-center gap-2 text-sm">
            <input type="checkbox" className="size-4" checked={chosen.includes(i.id)} onChange={(e) => change(e.target.checked ? [...chosen, i.id] : chosen.filter((id) => id !== i.id))} />
            {i.name}
          </label>
        ))}
      </div>
    </details>
  )
}
