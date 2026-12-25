import { useId } from 'react'
import { useWatch } from 'react-hook-form'
import type { UseFormReturn } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { ShieldCheck } from 'lucide-react'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { SectionCard } from '../../components/SectionCard'
import { type FormValues, RecordPanel } from '../organization/RecordPanel'
import { useCompanies } from '../tenancy/useCompanies'
import { ALL_PERMISSIONS, permissionGroupsFor, withoutPermission, withPermission } from './permissions'
import { BUILTIN_ROLES } from './roleOptions'

const key = (permission: string) => permission.replace('.', '_')
const chosenIn = (values: FormValues) => ALL_PERMISSIONS.map((p) => p.code).filter((code) => values[key(code)] === 'yes')

function PermissionBoxes({ form }: { form: UseFormReturn<FormValues> }) {
  const { t } = useTranslation()
  const id = useId()
  const groups = permissionGroupsFor(useCompanies().data?.modules ?? [])
  const chosen = chosenIn(useWatch({ control: form.control }) as FormValues)
  const choose = (code: string, on: boolean) => {
    const next = on ? withPermission(chosen, code) : withoutPermission(chosen, code)
    for (const p of ALL_PERMISSIONS) form.setValue(key(p.code), next.includes(p.code) ? 'yes' : '')
  }
  return (
    <div className="flex flex-col gap-4">
      <div>
        <h3 className="font-semibold">{t('access.allows')}</h3>
        <p className="text-sm text-muted-foreground">{t('access.allowsHint')}</p>
      </div>
      {groups.map((group) => (
        <fieldset key={group.key} className="min-w-0">
          <legend className="mb-1.5 text-sm font-semibold">{t(`access.group.${group.key}`)}</legend>
          <div className="divide-y rounded-lg border">
            {group.permissions.map(({ code, wide }) => (
              <label key={code} className="flex items-start gap-3 px-3.5 py-2.5 text-sm has-checked:bg-accent/40">
                <input
                  type="checkbox"
                  className="mt-0.5 shrink-0"
                  aria-labelledby={`${id}-${code}`}
                  aria-describedby={wide ? `${id}-${code}-wide` : undefined}
                  checked={chosen.includes(code)}
                  onChange={(event) => choose(code, event.target.checked)}
                />
                <span className="min-w-0">
                  <span id={`${id}-${code}`}>{t(`access.permission.${key(code)}`)}</span>
                  {wide && (
                    <span id={`${id}-${code}-wide`} className="block text-xs text-muted-foreground">
                      {t('access.wideOnly')}
                    </span>
                  )}
                </span>
              </label>
            ))}
          </div>
        </fieldset>
      ))}
      <p className="text-sm text-muted-foreground">{t('access.readyMadeOnly')}</p>
    </div>
  )
}

/** What a role allows, one line for each group. */
function Allows({ permissions }: { permissions: string[] }) {
  const { t } = useTranslation()
  const groups = permissionGroupsFor(useCompanies().data?.modules ?? [])
    .map((group) => ({ key: group.key, names: group.permissions.filter((p) => permissions.includes(p.code)).map((p) => t(`access.permission.${key(p.code)}`)) }))
    .filter((group) => group.names.length > 0)
  if (groups.length === 0) return t('access.allowsNothing')
  return groups.map((group) => (
    <span key={group.key} className="block">
      <span className="font-medium text-foreground">{t(`access.group.${group.key}`)}:</span> {group.names.join(', ')}
    </span>
  ))
}

export function Roles() {
  const { t } = useTranslation()

  return (
    <RecordPanel<components['schemas']['RoleView']>
      resource="roles"
      title={t('setup.tabs.roles')}
      description={t('setup.about.roles')}
      permission="roles.manage"
      roomy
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
      describe={(role) => <Allows permissions={role.permissions} />}
      blank={{ name: '', ...Object.fromEntries(ALL_PERMISSIONS.map((p) => [key(p.code), ''])) }}
      toForm={(role) => ({
        name: role.name,
        ...Object.fromEntries(ALL_PERMISSIONS.map((p) => [key(p.code), role.permissions.includes(p.code) ? 'yes' : ''])),
      })}
      fields={() => [{ name: 'name', label: t('setup.name'), required: true }]}
      extra={(form) => <PermissionBoxes form={form} />}
      save={(role, values) => {
        const body = {
          name: values.name,
          // Choices of a module that is off are not shown, but stay in the role for when it is on again.
          permissions: chosenIn(values),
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
