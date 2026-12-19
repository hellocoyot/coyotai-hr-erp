import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { RecordPanel } from '../organization/RecordPanel'

type Field = components['schemas']['CustomFieldView']
const TYPES = ['TEXT', 'NUMBER', 'DATE', 'DROPDOWN', 'YES_NO'] as const

/** Setup → Custom fields: extra fields on employee profiles, without changing the product. */
export function CustomFields() {
  const { t } = useTranslation()
  return (
    <RecordPanel<Field>
      resource="custom-fields"
      permission="customfields.manage"
      title={t('setup.tabs.custom-fields')}
      description={t('setup.about.custom-fields')}
      addLabel={t('employees.fields.add')}
      emptyText={t('employees.fields.empty')}
      list={async () => {
        const { data } = await api.GET('/api/v1/custom-fields')
        return { data: data ? { items: data } : undefined }
      }}
      describe={(f) => [t(`employees.fields.type.${f.type}`), f.required ? t('employees.fields.requiredShort') : ''].filter(Boolean).join(' · ')}
      blank={{ name: '', type: 'TEXT', choices: '', required: 'no', sortOrder: '0' }}
      toForm={(f) => ({ name: f.name, type: f.type, choices: f.choices.join('\n'), required: f.required ? 'yes' : 'no', sortOrder: String(f.sortOrder) })}
      fields={(values, editing) => [
        { name: 'name', label: t('employees.fields.name'), required: true },
        {
          name: 'type',
          label: t('employees.fields.kind'),
          type: 'select',
          // The kind cannot change once the field exists: values already typed would no longer fit.
          options: TYPES.filter((type) => !editing || type === editing.type).map((type) => ({ value: type, label: t(`employees.fields.type.${type}`) })),
        },
        ...(values.type === 'DROPDOWN' ? [{ name: 'choices', label: t('employees.fields.choices'), type: 'textarea' as const, required: true }] : []),
        {
          name: 'required',
          label: t('employees.fields.mustFill'),
          type: 'select',
          options: [
            { value: 'no', label: t('employees.no') },
            { value: 'yes', label: t('employees.yes') },
          ],
        },
        { name: 'sortOrder', label: t('setup.order'), type: 'number' },
      ]}
      save={(item, v) => {
        const body = {
          name: v.name,
          type: v.type as Field['type'],
          choices: v.type === 'DROPDOWN' ? v.choices.split('\n').map((c) => c.trim()).filter(Boolean) : [],
          required: v.required === 'yes',
          sortOrder: Number(v.sortOrder) || 0,
          version: item?.version,
        }
        return item
          ? api.PUT('/api/v1/custom-fields/{id}', { params: { path: { id: item.id } }, body })
          : api.POST('/api/v1/custom-fields', { body })
      }}
      setActive={(id, active) => api.PUT('/api/v1/custom-fields/{id}/active', { params: { path: { id } }, body: { active } })}
    />
  )
}
