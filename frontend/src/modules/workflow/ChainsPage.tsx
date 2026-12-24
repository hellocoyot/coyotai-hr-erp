import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { usePeople } from './usePeople'

type Chain = components['schemas']['ApprovalChainSetting']
type Choice = components['schemas']['RoleChoice']
type Kind = components['schemas']['ApprovalStepSetting']['kind']

/** What the editor holds for one step. Empty strings mean "not set". */
type Row = { kind: Kind; role: string; userId: string; field: string; op: string; value: string }

const KINDS: Kind[] = ['REPORTING_MANAGER', 'MANAGERS_MANAGER', 'DEPARTMENT_HEAD', 'ROLE', 'PERSON', 'COMPANY_ADMINS']
const OPERATORS = ['GT', 'GTE', 'LT', 'LTE', 'EQ', 'NE']

const toRows = (chain: Chain): Row[] =>
  chain.steps.map((s) => ({
    kind: s.kind,
    role: s.builtin ? `builtin:${s.builtin}` : s.roleId ? `role:${s.roleId}` : '',
    userId: s.userId ?? '',
    field: s.conditionField ?? '',
    op: s.conditionOp ?? '',
    value: s.conditionValue ?? '',
  }))

function Editor({ chain, choices }: { chain: Chain; choices: Choice[] }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const people = usePeople().data ?? []
  const [rows, setRows] = useState<Row[]>(toRows(chain))
  const [problem, setProblem] = useState('')
  const change = (index: number, patch: Partial<Row>) =>
    setRows((previous) => previous.map((row, i) => (i === index ? { ...row, ...patch } : row)))
  const move = (index: number, by: number) =>
    setRows((previous) => {
      const next = [...previous]
      const [item] = next.splice(index, 1)
      next.splice(index + by, 0, item)
      return next
    })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['approvals', 'chains'] })
  const save = useMutation({
    mutationFn: async () => {
      const steps = rows.map((row) => ({
        kind: row.kind,
        builtin: row.kind === 'ROLE' && row.role.startsWith('builtin:') ? row.role.slice(8) : undefined,
        roleId: row.kind === 'ROLE' && row.role.startsWith('role:') ? row.role.slice(5) : undefined,
        userId: row.kind === 'PERSON' ? row.userId || undefined : undefined,
        conditionField: row.field || undefined,
        conditionOp: row.field ? row.op || undefined : undefined,
        conditionValue: row.field ? row.value || undefined : undefined,
      }))
      const { error, response } = await api.PUT('/api/v1/approvals/chains/{type}', {
        params: { path: { type: chain.type } },
        body: { steps },
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
    },
    onSuccess: async () => {
      setProblem('')
      toast.success(t('approvals.chain.saved'))
      await refresh()
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  const reset = useMutation({
    mutationFn: async () => {
      await api.DELETE('/api/v1/approvals/chains/{type}', { params: { path: { type: chain.type } } })
    },
    onSuccess: async () => {
      toast.success(t('approvals.chain.reset'))
      await refresh()
    },
  })

  return (
    <Card className="gap-3 p-5">
      <div>
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{chain.label}</h2>
        <p className="text-sm text-muted-foreground">
          {chain.customised ? t('approvals.chain.custom') : t('approvals.chain.default')}
        </p>
      </div>
      <ol className="flex flex-col gap-3">
        {rows.map((row, index) => (
          <li key={index} className="flex flex-col gap-2 rounded-lg bg-background max-sm:not-first:border-t max-sm:not-first:pt-3 sm:border sm:p-3">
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
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="outline" disabled={rows.length >= 10} onClick={() => setRows([...rows, { kind: 'COMPANY_ADMINS', role: '', userId: '', field: '', op: '', value: '' }])}>
          <Plus aria-hidden />
          {t('approvals.chain.addStep')}
        </Button>
        <Button type="button" disabled={save.isPending} onClick={() => save.mutate()}>
          {t('setup.save')}
        </Button>
        {chain.customised && (
          <Button type="button" variant="ghost" disabled={reset.isPending} onClick={() => reset.mutate()}>
            {t('approvals.chain.useDefault')}
          </Button>
        )}
      </div>
      <p className="text-xs text-muted-foreground">{t('approvals.chain.note')}</p>
    </Card>
  )
}

/** Setup screen: who approves each kind of request. */
export function ChainsPage() {
  const { t } = useTranslation()
  const chains = useQuery({
    queryKey: ['approvals', 'chains'],
    queryFn: async () => (await api.GET('/api/v1/approvals/chains')).data ?? [],
  })
  const choices = useQuery({
    queryKey: ['approvals', 'chain-roles'],
    queryFn: async () => (await api.GET('/api/v1/approvals/chains/roles')).data ?? [],
  })
  return (
    <>
      <PageHeader title={t('approvals.chain.title')} description={t('approvals.chain.about')} />
      {(chains.isPending || choices.isPending) && <Skeleton className="h-40 w-full" />}
      {chains.isError && <p role="alert">{t('error.unknown')}</p>}
      <div className="flex flex-col gap-4">
        {chains.data && choices.data &&
          chains.data.map((chain) => (
            // A new key loads the saved or default chain into the editor.
            <Editor key={`${chain.type}-${chain.customised}-${JSON.stringify(chain.steps)}`} chain={chain} choices={choices.data} />
          ))}
      </div>
    </>
  )
}
