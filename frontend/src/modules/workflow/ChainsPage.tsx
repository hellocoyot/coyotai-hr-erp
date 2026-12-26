import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react'
import { type Dispatch, type SetStateAction, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { ListCard, ListRow } from '../../components/ListCard'
import { PageHeader } from '../../components/PageHeader'
import { PickList } from '../../components/PickList'
import { requestIcon } from './requestIcons'
import { usePeople } from './usePeople'

type Chain = components['schemas']['ApprovalChainSetting']
type Group = components['schemas']['ApprovalGroupSetting']
type StepSetting = components['schemas']['ApprovalStepSetting']
type Places = components['schemas']['ApprovalPlaces']
type Choice = components['schemas']['RoleChoice']
type Kind = components['schemas']['ApprovalStepSetting']['kind']

/** What the editor holds for one step. Empty strings mean "not set". */
type Row = { kind: Kind; role: string; userId: string; field: string; op: string; value: string }

const KINDS: Kind[] = ['REPORTING_MANAGER', 'MANAGERS_MANAGER', 'DEPARTMENT_HEAD', 'ROLE', 'PERSON', 'COMPANY_ADMINS']
const OPERATORS = ['GT', 'GTE', 'LT', 'LTE', 'EQ', 'NE']

const toRows = (steps: StepSetting[]): Row[] =>
  steps.map((s) => ({
    kind: s.kind,
    role: s.builtin ? `builtin:${s.builtin}` : s.roleId ? `role:${s.roleId}` : '',
    userId: s.userId ?? '',
    field: s.conditionField ?? '',
    op: s.conditionOp ?? '',
    value: s.conditionValue ?? '',
  }))

const toSteps = (rows: Row[]) =>
  rows.map((row) => ({
    kind: row.kind,
    builtin: row.kind === 'ROLE' && row.role.startsWith('builtin:') ? row.role.slice(8) : undefined,
    roleId: row.kind === 'ROLE' && row.role.startsWith('role:') ? row.role.slice(5) : undefined,
    userId: row.kind === 'PERSON' ? row.userId || undefined : undefined,
    conditionField: row.field || undefined,
    conditionOp: row.field ? row.op || undefined : undefined,
    conditionValue: row.field ? row.value || undefined : undefined,
  }))

async function ensureOk(result: Promise<{ error?: unknown; response: Response }>) {
  const { error, response } = await result
  if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
}

/** The steps, to change, add, reorder or take away. */
function StepRows({ rows, setRows, chain, choices }: { rows: Row[]; setRows: Dispatch<SetStateAction<Row[]>>; chain: Chain; choices: Choice[] }) {
  const { t } = useTranslation()
  const people = usePeople().data ?? []
  const change = (index: number, patch: Partial<Row>) =>
    setRows((previous) => previous.map((row, i) => (i === index ? { ...row, ...patch } : row)))
  const move = (index: number, by: number) => setRows((previous) => moved(previous, index, by))
  return (
    <>
      <ol className="flex flex-col gap-3">
        {rows.map((row, index) => (
          <li key={index} className="flex flex-col gap-2 rounded-lg border bg-muted/40 p-3.5">
            <div className="flex flex-wrap items-center gap-2 sm:items-end">
              <span className="text-sm font-semibold sm:pb-2.5">{index + 1}.</span>
              <div className="min-w-0 max-sm:order-1 max-sm:basis-full sm:flex-1">
                <SelectField label={t('approvals.chain.who')} value={row.kind} onChange={(e) => change(index, { kind: e.target.value as Kind })}>
                  {KINDS.map((kind) => (
                    <option key={kind} value={kind}>
                      {t(`approvals.kind_.${kind}`)}
                    </option>
                  ))}
                </SelectField>
              </div>
              <div className="ms-auto flex gap-1">
                <Button type="button" variant="ghost" size="icon" aria-label={t('approvals.chain.up')} disabled={index === 0} onClick={() => move(index, -1)}>
                  <ArrowUp />
                </Button>
                <Button type="button" variant="ghost" size="icon" aria-label={t('approvals.chain.down')} disabled={index === rows.length - 1} onClick={() => move(index, 1)}>
                  <ArrowDown />
                </Button>
                <Button type="button" variant="ghost" size="icon" aria-label={t('approvals.chain.removeStep')} disabled={rows.length === 1} onClick={() => setRows(rows.filter((_, i) => i !== index))}>
                  <Trash2 />
                </Button>
              </div>
            </div>
            {row.kind === 'ROLE' && (
              <SelectField label={t('approvals.chain.role')} value={row.role} onChange={(e) => change(index, { role: e.target.value })}>
                <option value="">{t('approvals.chain.choose')}</option>
                {choices.map((c) => (
                  <option key={c.builtin ?? c.roleId} value={c.builtin ? `builtin:${c.builtin}` : `role:${c.roleId}`}>
                    {c.builtin ? t(`access.builtin.${c.builtin}`) : c.name}
                  </option>
                ))}
              </SelectField>
            )}
            {row.kind === 'PERSON' && (
              <SelectField label={t('approvals.chain.person')} value={row.userId} onChange={(e) => change(index, { userId: e.target.value })}>
                <option value="">{t('approvals.chain.choose')}</option>
                {people.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </SelectField>
            )}
            {row.kind === 'ROLE' && <p className="text-xs text-muted-foreground">{t('approvals.chain.roleHint')}</p>}
            {row.kind !== 'COMPANY_ADMINS' && row.kind !== 'ROLE' && row.kind !== 'PERSON' && (
              <p className="text-xs text-muted-foreground">{t('approvals.chain.needsEmployees')}</p>
            )}
            {chain.conditionFields.length > 0 && (
              <div className="grid gap-2 sm:grid-cols-3">
                <SelectField
                  label={t('approvals.chain.onlyIf')}
                  value={row.field}
                  onChange={(e) => change(index, { field: e.target.value, op: e.target.value ? row.op || 'GT' : '' })}
                >
                  <option value="">{t('approvals.chain.always')}</option>
                  {chain.conditionFields.map((field) => (
                    <option key={field} value={field}>
                      {field}
                    </option>
                  ))}
                </SelectField>
                {row.field && (
                  <>
                    <SelectField label={t('approvals.chain.is')} value={row.op} onChange={(e) => change(index, { op: e.target.value })}>
                      {OPERATORS.map((op) => (
                        <option key={op} value={op}>
                          {t(`approvals.chain.op.${op}`)}
                        </option>
                      ))}
                    </SelectField>
                    <Field label={t('approvals.chain.value')} value={row.value} onChange={(e) => change(index, { value: e.target.value })} />
                  </>
                )}
              </div>
            )}
          </li>
        ))}
      </ol>
      <div>
        <Button type="button" variant="outline" disabled={rows.length >= 10} onClick={() => setRows([...rows, { kind: 'COMPANY_ADMINS', role: '', userId: '', field: '', op: '', value: '' }])}>
          <Plus aria-hidden />
          {t('approvals.chain.addStep')}
        </Button>
      </div>
    </>
  )
}

function moved<T>(list: T[], index: number, by: number): T[] {
  const next = [...list]
  const [item] = next.splice(index, 1)
  next.splice(index + by, 0, item)
  return next
}

/** One set of steps: the standard ones, or different ones ({@code group}; 'new' to add) with who they are for. */
function Editor({ chain, group, choices, places, close }: { chain: Chain; group?: Group | 'new'; choices: Choice[]; places: Places; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const existing = group === 'new' ? undefined : group
  const [rows, setRows] = useState<Row[]>(toRows(existing?.steps ?? chain.steps))
  const [who, setWho] = useState({ branchIds: existing?.branchIds ?? [], departmentIds: existing?.departmentIds ?? [], kindIds: existing?.kindIds ?? [] })
  const [problem, setProblem] = useState('')
  const done = async (text: string) => {
    toast.success(text)
    await queryClient.invalidateQueries({ queryKey: ['approvals', 'chains'] })
    close()
  }
  const failed = (error: Error) => setProblem(t(`error.${error.message}`, t('error.unknown')))
  const save = useMutation({
    mutationFn: () => {
      const steps = toSteps(rows)
      const type = chain.type
      if (!group) return ensureOk(api.PUT('/api/v1/approvals/chains/{type}', { params: { path: { type } }, body: { steps } }))
      const body = { ...who, steps }
      return ensureOk(
        existing
          ? api.PUT('/api/v1/approvals/chains/{type}/groups/{id}', { params: { path: { type, id: existing.id } }, body })
          : api.POST('/api/v1/approvals/chains/{type}/groups', { params: { path: { type } }, body }),
      )
    },
    onSuccess: () => done(t('approvals.chain.saved')),
    onError: failed,
  })
  /** Back to the standard chain, or these different steps taken away. */
  const remove = useMutation({
    mutationFn: () =>
      ensureOk(
        existing
          ? api.DELETE('/api/v1/approvals/chains/{type}/groups/{id}', { params: { path: { type: chain.type, id: existing.id } } })
          : api.DELETE('/api/v1/approvals/chains/{type}', { params: { path: { type: chain.type } } }),
      ),
    onSuccess: () => done(t(existing ? 'approvals.chain.group.removed' : 'approvals.chain.reset')),
    onError: failed,
  })
  const lists = [
    { key: 'branchIds', title: t('approvals.chain.group.branches'), items: places.branches },
    { key: 'departmentIds', title: t('approvals.chain.group.departments'), items: places.departments },
    { key: 'kindIds', title: t('approvals.chain.group.kinds'), items: chain.kinds },
  ] as const

  return (
    <div className="flex flex-col gap-4 px-5 pb-6">
      <p className="-mt-3 text-sm text-muted-foreground">{t('approvals.chain.note')}</p>
      {group && (
        <fieldset className="flex flex-col gap-3">
          <legend className="text-sm font-medium">{t('approvals.chain.group.who')}</legend>
          <p className="text-sm text-muted-foreground">{t('approvals.chain.group.whoHint')}</p>
          {lists.map(({ key, title, items }) => {
            const shown = items.filter((i) => i.active || who[key].includes(i.id))
            return shown.length > 0 && <PickList key={key} title={title} items={shown} chosen={who[key]} change={(ids) => setWho((w) => ({ ...w, [key]: ids }))} />
          })}
        </fieldset>
      )}
      <StepRows rows={rows} setRows={setRows} chain={chain} choices={choices} />
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button type="button" size="lg" disabled={save.isPending} onClick={() => save.mutate()}>
          {t('setup.save')}
        </Button>
        {(existing || (!group && chain.customised)) && (
          <Button type="button" size="lg" variant="outline" disabled={remove.isPending} onClick={() => remove.mutate()}>
            {t(existing ? 'approvals.chain.group.remove' : 'approvals.chain.useDefault')}
          </Button>
        )}
        <Button type="button" size="lg" variant="ghost" onClick={close}>
          {t('setup.cancel')}
        </Button>
      </div>
    </div>
  )
}

/** Who decides, step by step, in one line each. */
function Steps({ steps, choices }: { steps: StepSetting[]; choices: Choice[] }) {
  const { t } = useTranslation()
  const people = usePeople().data ?? []
  const who = (step: StepSetting) => {
    if (step.kind === 'ROLE') return step.builtin ? t(`access.builtin.${step.builtin}`) : choices.find((c) => c.roleId === step.roleId)?.name
    if (step.kind === 'PERSON') return people.find((p) => p.id === step.userId)?.name
    return undefined
  }
  return (
    <ol className="mt-2 flex flex-col gap-1.5">
      {steps.map((step, index) => (
        <li key={index} className="flex items-start gap-2.5">
          <span className="grid size-5 shrink-0 place-items-center rounded-full bg-accent text-xs font-semibold text-accent-foreground tabular-nums">{index + 1}</span>
          <span className="min-w-0 break-words">
            {who(step) ?? t(`approvals.kind_.${step.kind}`)}
            {step.conditionField && <span className="text-muted-foreground"> ({t('approvals.chain.some')})</span>}
          </span>
        </li>
      ))}
    </ol>
  )
}

/** What can be done with one kind of request, and its different steps in the order they are tried. */
function Groups({ chain, choices, places, open }: { chain: Chain; choices: Choice[]; places: Places; open: (group?: Group | 'new') => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const order = useMutation({
    mutationFn: (ids: string[]) => ensureOk(api.PUT('/api/v1/approvals/chains/{type}/group-order', { params: { path: { type: chain.type } }, body: { ids } })),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['approvals', 'chains'] }),
  })
  const names = (ids: string[], items: { id: string; name: string }[]) => ids.map((id) => items.find((i) => i.id === id)?.name ?? '…').join(', ')
  const who = (g: Group) =>
    [names(g.departmentIds, places.departments), names(g.branchIds, places.branches), names(g.kindIds, chain.kinds)].filter(Boolean).join(' · ')
  const shift = (index: number, by: number) => order.mutate(moved(chain.groups, index, by).map((g) => g.id))
  return (
    <div className="mt-3 flex flex-col gap-2">
      <div className="flex flex-wrap gap-1">
        <Button variant="outline" size="sm" aria-label={`${t('setup.edit')}: ${chain.label}`} onClick={() => open()}>
          {t('setup.edit')}
        </Button>
        <Button variant="ghost" size="sm" aria-label={`${t('approvals.chain.group.add')}: ${chain.label}`} onClick={() => open('new')}>
          <Plus aria-hidden />
          {t('approvals.chain.group.add')}
        </Button>
      </div>
      {chain.groups.length > 0 && (
        <>
          <h3 className="mt-2 font-sans text-sm font-semibold">{t('approvals.chain.group.title')}</h3>
          <p className="text-muted-foreground">{t('approvals.chain.group.hint')}</p>
          <ol aria-label={`${t('approvals.chain.group.title')}: ${chain.label}`} className="flex flex-col gap-2">
            {chain.groups.map((group, index) => (
              <li key={group.id} className="rounded-lg border p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="min-w-0 font-medium break-words">{t('approvals.chain.group.for', { who: who(group) })}</p>
                  <div className="flex gap-1">
                    {chain.groups.length > 1 && (
                      <>
                        <Button variant="ghost" size="icon-sm" aria-label={`${t('approvals.chain.group.earlier')}: ${who(group)}`} disabled={index === 0 || order.isPending} onClick={() => shift(index, -1)}>
                          <ArrowUp />
                        </Button>
                        <Button variant="ghost" size="icon-sm" aria-label={`${t('approvals.chain.group.later')}: ${who(group)}`} disabled={index === chain.groups.length - 1 || order.isPending} onClick={() => shift(index, 1)}>
                          <ArrowDown />
                        </Button>
                      </>
                    )}
                    <Button variant="outline" size="sm" aria-label={`${t('setup.edit')}: ${chain.label}, ${who(group)}`} onClick={() => open(group)}>
                      {t('setup.edit')}
                    </Button>
                  </div>
                </div>
                <Steps steps={group.steps} choices={choices} />
              </li>
            ))}
          </ol>
        </>
      )}
    </div>
  )
}

/** Setup → Approval chains: who approves each kind of request; one opens to change its steps. */
export function ChainsPage() {
  const { t } = useTranslation()
  const [open, setOpen] = useState<{ chain: Chain; group?: Group | 'new' }>()
  const chains = useQuery({
    queryKey: ['approvals', 'chains'],
    queryFn: async () => (await api.GET('/api/v1/approvals/chains')).data ?? [],
  })
  const choices = useQuery({
    queryKey: ['approvals', 'chain-roles'],
    queryFn: async () => (await api.GET('/api/v1/approvals/chains/roles')).data ?? [],
  })
  const places = useQuery({
    queryKey: ['approvals', 'chain-places'],
    queryFn: async () => (await api.GET('/api/v1/approvals/chains/places')).data ?? { branches: [], departments: [] },
  })
  const group = open?.group === 'new' ? undefined : open?.group
  return (
    <>
      <PageHeader title={t('approvals.chain.title')} description={t('approvals.chain.about')} />
      {(chains.isPending || choices.isPending || places.isPending) && <Skeleton className="h-40 w-full" />}
      {chains.isError && <p role="alert">{t('error.unknown')}</p>}
      {chains.data && choices.data && places.data && (
        <ListCard label={t('approvals.chain.title')}>
          {chains.data.map((chain) => (
            <ListRow
              key={chain.type}
              icon={requestIcon(chain.type)}
              title={chain.label}
            >
              <p className="text-muted-foreground">{chain.customised ? t('approvals.chain.custom') : t('approvals.chain.default')}</p>
              <Steps steps={chain.steps} choices={choices.data} />
              <Groups chain={chain} choices={choices.data} places={places.data} open={(next) => setOpen({ chain, group: next })} />
            </ListRow>
          ))}
        </ListCard>
      )}
      <Sheet open={!!open} onOpenChange={(next) => !next && setOpen(undefined)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-xl" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{open?.group ? t('approvals.chain.group.new', { name: open.chain.label }) : open?.chain.label}</SheetTitle>
          </SheetHeader>
          {open && choices.data && places.data && (
            <Editor key={`${open.chain.type}:${group?.id ?? open.group ?? ''}`} chain={open.chain} group={open.group} choices={choices.data} places={places.data} close={() => setOpen(undefined)} />
          )}
        </SheetContent>
      </Sheet>
    </>
  )
}
