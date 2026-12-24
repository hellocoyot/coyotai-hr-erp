import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { BUILTIN_ROLES, SCOPES, type Scope } from './roleOptions'
import { controlClass } from '../../components/Form'
import { cn } from 'cn'

type Person = components['schemas']['Person']
type Choice = { scopeType: Scope; scopeIds: string[] }

const paths = {
  BRANCHES: '/api/v1/organization/branches',
  LEGAL_ENTITIES: '/api/v1/organization/legal-entities',
  DEPARTMENTS: '/api/v1/organization/departments',
} as const

/** Which branches, legal companies or departments a limited role covers. */
function Parts({ scope, chosen, change }: { scope: keyof typeof paths; chosen: string[]; change: (ids: string[]) => void }) {
  const parts = useQuery({
    queryKey: ['organization', 'parts', scope],
    queryFn: async () => {
      const { data } = await api.GET(paths[scope])
      if (!data) throw new Error('unavailable')
      return data.items.map((item) => ({ id: item.id, name: item.name }))
    },
  })
  return (
    <div className="flex flex-col gap-1 ps-7 text-sm">
      {parts.data?.map((part) => (
        <label key={part.id} className="flex items-center gap-2">
          <input
            type="checkbox"
            checked={chosen.includes(part.id)}
            onChange={(e) => change(e.target.checked ? [...chosen, part.id] : chosen.filter((id) => id !== part.id))}
          />
          {part.name}
        </label>
      ))}
    </div>
  )
}

export function RoleEditor({ person, close }: { person: Person; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  // Keys are a built-in role's code, or the id of one of the company's own roles.
  const [chosen, setChosen] = useState<Record<string, Choice>>(() =>
    Object.fromEntries(
      person.roles.map((r) => [r.builtin ?? r.roleId!, { scopeType: r.scopeType, scopeIds: r.scopeIds ?? [] }]),
    ),
  )
  const custom = useQuery({
    queryKey: ['organization', 'roles'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/roles')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const save = useMutation({
    mutationFn: async () => {
      const roles = Object.entries(chosen).map(([id, choice]) => {
        const builtin = BUILTIN_ROLES.find((role) => role === id)
        return { builtin, roleId: builtin ? undefined : id, ...choice }
      })
      const { error, response } = await api.PUT('/api/v1/access/people/{membershipId}/roles', {
        params: { path: { membershipId: person.id } },
        body: { roles },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    // The change may be to the signed-in person's own permissions.
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['companies'] })
      await queryClient.invalidateQueries({ queryKey: ['organization', 'people'] })
      toast.success(t('access.saved'))
      close()
    },
  })

  const options = [
    ...BUILTIN_ROLES.map((role) => ({ id: role as string, name: t(`access.builtin.${role}`) })),
    ...(custom.data ?? []).filter((r) => r.active || chosen[r.id]).map((r) => ({ id: r.id, name: r.name })),
  ]
  const toggle = (id: string, on: boolean) => {
    const next = { ...chosen }
    if (on) next[id] = { scopeType: 'COMPANY', scopeIds: [] }
    else delete next[id]
    setChosen(next)
  }

  return (
    <div className="flex flex-col gap-3 px-5 pb-6">
      <p className="text-sm text-muted-foreground">{t('access.everyoneNote')}</p>
      {options.map((option) => {
        const choice = chosen[option.id]
        return (
          <div key={option.id} className="flex flex-col gap-1">
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={!!choice} onChange={(e) => toggle(option.id, e.target.checked)} />
              {option.name}
            </label>
            {choice && option.id !== 'COMPANY_ADMIN' && (
              <select
                aria-label={`${t('access.reach')}: ${option.name}`}
                className={cn(controlClass, 'ms-7 w-auto')}
                value={choice.scopeType}
                onChange={(e) =>
                  setChosen({ ...chosen, [option.id]: { scopeType: e.target.value as Scope, scopeIds: [] } })
                }
              >
                {SCOPES.map((scope) => (
                  <option key={scope} value={scope}>
                    {t(scope === 'COMPANY' ? 'access.companyWide' : `access.${scope}`)}
                  </option>
                ))}
              </select>
            )}
            {choice && choice.scopeType !== 'COMPANY' && (
              <Parts
                scope={choice.scopeType}
                chosen={choice.scopeIds}
                change={(scopeIds) => setChosen({ ...chosen, [option.id]: { ...choice, scopeIds } })}
              />
            )}
          </div>
        )
      })}
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${save.error.message}`, t('error.unknown'))}
        </p>
      )}
      <div className="mt-2 flex justify-end gap-2">
        <Button variant="outline" onClick={close}>
          {t('setup.cancel')}
        </Button>
        <Button disabled={save.isPending} onClick={() => save.mutate()}>
          {t('setup.save')}
        </Button>
      </div>
    </div>
  )
}
