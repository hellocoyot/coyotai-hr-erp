import { useWatch } from 'react-hook-form'
import type { UseFormReturn } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { type FormValues, RecordPanel } from '../organization/RecordPanel'
import { BUILTIN_ROLES } from './roleOptions'

/** Permissions a company's own role may include. Managing roles is never one of them. */
const PERMISSIONS = ['organization.view', 'organization.edit', 'members.view', 'members.manage']
const key = (permission: string) => permission.replace('.', '_')

function PermissionBoxes({ form }: { form: UseFormReturn<FormValues> }) {
  const { t } = useTranslation()
  const values = useWatch({ control: form.control }) as FormValues
  return (
    <fieldset className="flex flex-col gap-2">
      <legend className="mb-1 font-semibold">{t('access.allows')}</legend>
      {PERMISSIONS.map((permission) => (
        <label key={permission} className="flex items-center gap-2">
          <input
            type="checkbox"
            checked={values[key(permission)] === 'yes'}
            onChange={(event) => form.setValue(key(permission), event.target.checked ? 'yes' : '')}
          />
          {t(`access.permission.${key(permission)}`)}
        </label>
      ))}
    </fieldset>
  )
}

export function Roles() {
  const { t } = useTranslation()
  const names = (permissions: string[]) => permissions.map((p) => t(`access.permission.${key(p)}`)).join(', ')

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-gray-600">{t('access.automatic')}</p>
      <h2 className="font-semibold">{t('access.readyMade')}</h2>
      <p className="text-sm">{BUILTIN_ROLES.map((role) => t(`access.builtin.${role}`)).join(' · ')}</p>
      <h2 className="font-semibold">{t('access.own')}</h2>
      <RecordPanel<components['schemas']['RoleView']>
        resource="roles"
        permission="roles.manage"
        list={() => api.GET('/api/v1/access/roles')}
        describe={(role) => names(role.permissions)}
        blank={{ name: '', ...Object.fromEntries(PERMISSIONS.map((p) => [key(p), ''])) }}
        toForm={(role) => ({
          name: role.name,
          ...Object.fromEntries(PERMISSIONS.map((p) => [key(p), role.permissions.includes(p) ? 'yes' : ''])),
        })}
        fields={() => [{ name: 'name', label: t('setup.name'), required: true }]}
        extra={(form) => <PermissionBoxes form={form} />}
        save={(role, values) => {
          const body = {
            name: values.name,
            permissions: PERMISSIONS.filter((p) => values[key(p)] === 'yes'),
            version: role?.version,
          }
          return role
            ? api.PUT('/api/v1/access/roles/{id}', { params: { path: { id: role.id } }, body })
            : api.POST('/api/v1/access/roles', { body })
        }}
        setActive={(id, active) =>
          api.POST('/api/v1/access/roles/{id}/active', { params: { path: { id } }, body: { active } })
        }
      />
    </div>
  )
}
