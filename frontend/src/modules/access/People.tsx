import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field } from '../../components/Form'
import { useCan } from '../tenancy/useCompanies'
import { RoleEditor } from './RoleEditor'
import { BUILTIN_ROLES } from './roleOptions'

function InviteForm() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const invite = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/company/members', { body: { email, fullName } })
      if (response.status === 409) throw new Error('name.taken')
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      setFullName('')
      setEmail('')
      await queryClient.invalidateQueries({ queryKey: ['organization', 'people'] })
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-3 rounded-md border border-gray-200 p-3"
      onSubmit={(event) => {
        event.preventDefault()
        invite.mutate()
      }}
    >
      <h2 className="font-semibold">{t('access.invite')}</h2>
      <Field label={t('access.fullName')} value={fullName} onChange={(e) => setFullName(e.target.value)} />
      <Field label={t('fields.email')} type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
      {invite.isError && (
        <p role="alert" className="text-sm text-red-700">
          {invite.error.message === 'name.taken' ? t('error.member.exists') : t('error.check')}
        </p>
      )}
      <Button busy={invite.isPending}>{t('access.send')}</Button>
    </form>
  )
}

export function People() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const canManage = useCan('members.manage')
  const canAssign = useCan('roles.manage')
  const [editing, setEditing] = useState<components['schemas']['Person'] | null>(null)
  const people = useQuery({
    queryKey: ['organization', 'people'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/people')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const roles = useQuery({
    queryKey: ['organization', 'roles'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/roles')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.POST('/api/v1/company/members/{id}/deactivate', {
        params: { path: { id } },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['organization', 'people'] }),
  })

  if (people.isPending) return <p>{t('app.loading')}</p>
  if (people.isError) return <p role="alert">{t('error.unknown')}</p>
  if (editing) return <RoleEditor person={editing} close={() => setEditing(null)} />

  // Ready-made roles first, in their usual order, then the company's own.
  const rank = (builtin?: string) => {
    const index = BUILTIN_ROLES.findIndex((role) => role === builtin)
    return index < 0 ? BUILTIN_ROLES.length : index
  }
  const roleNames = (person: components['schemas']['Person']) =>
    [...person.roles]
      .sort((a, b) => rank(a.builtin) - rank(b.builtin))
      .map((r) => (r.builtin ? t(`access.builtin.${r.builtin}`) : roles.data?.find((c) => c.id === r.roleId)?.name))
      .filter(Boolean)
      .join(', ') || t('access.noRole')

  return (
    <div className="flex flex-col gap-3">
      {canManage && <InviteForm />}
      {remove.isError && (
        <p role="alert" className="text-sm text-red-700">
          {t(`error.${remove.error.message}`, t('error.unknown'))}
        </p>
      )}
      <ul className="divide-y divide-gray-200">
        {people.data.map((person) => (
          <li key={person.id} className={`flex flex-col gap-1 py-3 ${person.status === 'ACTIVE' ? '' : 'text-gray-400'}`}>
            <p className="font-medium">{person.fullName}</p>
            <p className="text-sm break-all">{person.email}</p>
            <p className="text-sm">{person.status === 'ACTIVE' ? roleNames(person) : t('access.removed')}</p>
            {person.status === 'ACTIVE' && (
              <div className="flex gap-3 text-sm text-teal-700">
                {canAssign && (
                  <button type="button" className="underline" onClick={() => setEditing(person)}>
                    {t('access.changeRoles')}
                  </button>
                )}
                {canManage && (
                  <button type="button" className="underline" onClick={() => remove.mutate(person.id)}>
                    {t('access.remove')}
                  </button>
                )}
              </div>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
