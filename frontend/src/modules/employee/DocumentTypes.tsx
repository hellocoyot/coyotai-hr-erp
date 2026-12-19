import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { RecordPanel } from '../organization/RecordPanel'
import { useJobChoices } from './useJobChoices'

type Kind = components['schemas']['DocumentTypeView']

/** Setup → Document types: the kinds of document kept per employee, and who must have which. */
export function DocumentTypes() {
  const { t } = useTranslation()
  const choices = useJobChoices()
  const employmentTypes = choices.data?.employmentTypes ?? []
  return (
    <RecordPanel<Kind>
      resource="document-types"
      permission="documents.types_manage"
      title={t('setup.tabs.document-types')}
      description={t('setup.about.document-types')}
      addLabel={t('documentTypes.add')}
      list={async () => {
        const { data } = await api.GET('/api/v1/document-types')
        return { data: data ? { items: data } : undefined }
      }}
      describe={(x) => [x.hasExpiry ? t('documentTypes.hasExpiryShort') : '', x.confidential ? t('documentTypes.confidentialShort') : '', x.mandatoryFor.length ? t('documentTypes.mandatoryShort') : ''].filter(Boolean).join(' · ')}
      blank={{ name: '', hasExpiry: 'no', confidential: 'no', sortOrder: '0' }}
      toForm={(x) => ({
        name: x.name,
        hasExpiry: x.hasExpiry ? 'yes' : 'no',
        confidential: x.confidential ? 'yes' : 'no',
        sortOrder: String(x.sortOrder),
        ...Object.fromEntries(x.mandatoryFor.map((id) => [`m_${id}`, 'true'])),
      })}
      fields={() => {
        const yesNo = [
          { value: 'no', label: t('employees.no') },
          { value: 'yes', label: t('employees.yes') },
        ]
        return [
          { name: 'name', label: t('documentTypes.name'), required: true },
          { name: 'hasExpiry', label: t('documentTypes.hasExpiry'), type: 'select' as const, options: yesNo },
          { name: 'confidential', label: t('documentTypes.confidential'), type: 'select' as const, options: yesNo },
          { name: 'sortOrder', label: t('setup.order'), type: 'number' as const },
        ]
      }}
      extra={(form) => (
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-sm font-medium">{t('documentTypes.mandatoryFor')}</legend>
          <p className="text-xs text-muted-foreground">{t('documentTypes.mandatoryHint')}</p>
          {employmentTypes.map((e) => (
            <label key={e.id} className="flex items-center gap-2 text-sm">
              <input type="checkbox" className="size-4" {...form.register(`m_${e.id}`)} />
              {e.name}
            </label>
          ))}
        </fieldset>
      )}
      save={(item, v) => {
        const body = {
          name: v.name,
          hasExpiry: v.hasExpiry === 'yes',
          confidential: v.confidential === 'yes',
          sortOrder: Number(v.sortOrder) || 0,
          mandatoryFor: employmentTypes.filter((e) => v[`m_${e.id}`] === 'true' || (v[`m_${e.id}`] as unknown) === true).map((e) => e.id),
          version: item?.version,
        }
        return item
          ? api.PUT('/api/v1/document-types/{id}', { params: { path: { id: item.id } }, body })
          : api.POST('/api/v1/document-types', { body })
      }}
      setActive={(id, active) => api.PUT('/api/v1/document-types/{id}/active', { params: { path: { id } }, body: { active } })}
    />
  )
}
