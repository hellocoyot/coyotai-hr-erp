import { useWatch } from 'react-hook-form'
import type { UseFormReturn } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { ShieldCheck } from 'lucide-react'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { SectionCard } from '../../components/SectionCard'
import { type FormValues, RecordPanel } from '../organization/RecordPanel'
import { BUILTIN_ROLES } from './roleOptions'

/** Permissions a company's own role may include. Managing roles is never one of them. */
const PERMISSIONS = ['organization.view', 'organization.edit', 'members.view', 'members.manage', 'audit.view', 'notifications.manage', 'workflow.manage']
const key = (permission: string) => permission.replace('.', '_')

function PermissionBoxes({ form }: { form: UseFormReturn<FormValues> }) {
  const { t } = useTranslation()
  const values = useWatch({ control: form.control }) as FormValues
  return (
    <fieldset className="flex flex-col gap-3 rounded-lg border p-3">
      <legend className="px-1 text-sm font-semibold">{t('access.allows')}</legend>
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
    <RecordPanel<components['schemas']['RoleView']>
      resource="roles"
      title={t('setup.tabs.roles')}
      description={t('setup.about.roles')}
      permission="roles.manage"
      addLabel={t('access.addRole')}
      listTitle={t('access.own')}
      emptyText={t('access.noOwnRoles')}
      intro={
        <SectionCard icon={ShieldCheck} title={t('access.readyMade')} padded={false}>
          <ul className="grid sm:grid-cols-2 lg:grid-cols-3">
            {BUILTIN_ROLES.map((role) => (
              // Each box draws its own lines, so they meet whatever the number of columns.
              <li key={role} className="-mb-px border-b px-4 py-4 sm:border-e sm:px-5">
                <p className="font-semibold">{t(`access.builtin.${role}`)}</p>
                <p className="mt-0.5 text-sm text-muted-foreground">{t(`access.builtinAbout.${role}`)}</p>
              </li>
            ))}
          </ul>
        </SectionCard>
      }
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
  )
}
