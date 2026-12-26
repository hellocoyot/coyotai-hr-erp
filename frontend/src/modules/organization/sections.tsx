import { useQuery } from '@tanstack/react-query'
import { type UseFormReturn, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { ExportButton } from '../dataio/ExportButton'
import { ImportButton } from '../dataio/ImportButton'
import { PageHeader } from '../../components/PageHeader'
import { PersonSearch } from '../employee/PersonSearch'
import { type FieldSpec, type FormValues, RecordPanel } from './RecordPanel'
import { WeeklyOffFields } from './WeeklyOffFields'
import { formToOffs, offsToForm } from './weeklyOffs'

function Loading() {
  const { t } = useTranslation()
  return (
    <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
      <Skeleton className="h-8 w-48" />
      <Skeleton className="h-14 w-full" />
      <Skeleton className="h-14 w-full" />
    </div>
  )
}

const optional = (value?: string) => (value?.trim() ? value.trim() : undefined)
const number = (value?: string) => (value?.trim() ? Number(value) : undefined)

function useReference() {
  return useQuery({
    queryKey: ['organization', 'reference'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/organization/reference')
      if (!data) throw new Error('unavailable')
      return data
    },
    staleTime: Infinity,
  })
}

export function LegalEntities() {
  const { t } = useTranslation()
  const reference = useReference()
  if (!reference.data) return <Loading />
  const { countries, registrationTypes } = reference.data
  const months = [...Array(12).keys()].map((i) => ({ value: String(i + 1), label: t(`setup.month.${i + 1}`) }))

  return (
    <RecordPanel<components['schemas']['LegalEntityView']>
      resource="legal-entities"
      title={t('setup.tabs.legal-companies')}
      description={t('setup.about.legal-companies')}
      tools={<ExportButton report="legal-companies" permission="organization.view" />}
      list={() => api.GET('/api/v1/organization/legal-entities')}
      describe={(e) => `${e.countryCode} · ${e.currency}`}
      blank={{ name: '', countryCode: 'IN', currency: 'INR', fiscalYearStartMonth: '4', address: '', letterhead: '' }}
      toForm={(e) => ({
        name: e.name,
        countryCode: e.countryCode,
        currency: e.currency,
        fiscalYearStartMonth: String(e.fiscalYearStartMonth),
        address: e.address ?? '',
        letterhead: e.letterhead ?? '',
        ...Object.fromEntries(Object.entries(e.registrations).map(([code, value]) => [`reg_${code}`, value])),
      })}
      fields={(values) => [
        { name: 'name', label: t('setup.name'), required: true },
        {
          name: 'countryCode',
          label: t('setup.legal.country'),
          type: 'select',
          options: countries.map((c) => ({ value: c.code, label: c.name })),
        },
        { name: 'currency', label: t('setup.legal.currency'), required: true },
        { name: 'fiscalYearStartMonth', label: t('setup.legal.yearStart'), type: 'select', options: months },
        { name: 'address', label: t('setup.address'), type: 'textarea' },
        { name: 'letterhead', label: t('setup.legal.letterhead'), type: 'textarea' },
        ...registrationTypes
          .filter((type) => type.countryCode === values.countryCode)
          .map((type): FieldSpec => ({ name: `reg_${type.code}`, label: type.label })),
      ]}
      extra={(form) => (
        <Button
          type="button"
          variant="link"
          className="h-auto self-start px-0"
          onClick={() => {
            const country = countries.find((c) => c.code === form.getValues('countryCode'))
            if (!country) return
            form.setValue('currency', country.currency)
            form.setValue('fiscalYearStartMonth', String(country.fiscalYearStartMonth))
          }}
        >
          {t('setup.legal.useDefaults')}
        </Button>
      )}
      save={(item, v) => {
        const body = {
          name: v.name,
          countryCode: v.countryCode,
          currency: v.currency.trim().toUpperCase(),
          fiscalYearStartMonth: Number(v.fiscalYearStartMonth),
          address: optional(v.address),
          letterhead: optional(v.letterhead),
          registrations: Object.fromEntries(
            registrationTypes
              .filter((type) => type.countryCode === v.countryCode)
              .map((type) => [type.code, v[`reg_${type.code}`] ?? '']),
          ),
          version: item?.version,
        }
        return item
          ? api.PUT('/api/v1/organization/legal-entities/{id}', { params: { path: { id: item.id } }, body })
          : api.POST('/api/v1/organization/legal-entities', { body })
      }}
      setActive={(id, active) =>
        api.POST('/api/v1/organization/legal-entities/{id}/active', { params: { path: { id } }, body: { active } })
      }
    />
  )
}

export function Branches() {
  const { t } = useTranslation()
  const reference = useReference()
  const entities = useQuery({
    queryKey: ['organization', 'legal-entities'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/organization/legal-entities')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  if (!reference.data || !entities.data) return <Loading />
  const usable = entities.data.filter((e) => e.active)
  if (entities.data.length === 0) {
    return (
      <>
        <PageHeader title={t('setup.tabs.branches')} description={t('setup.about.branches')} />
        <Card className="p-8 text-center text-muted-foreground">{t('setup.branch.needCompany')}</Card>
      </>
    )
  }

  return (
    <RecordPanel<components['schemas']['BranchView']>
      resource="branches"
      title={t('setup.tabs.branches')}
      description={t('setup.about.branches')}
      tools={<ExportButton report="branches" permission="organization.view" />}
      list={() => api.GET('/api/v1/organization/branches')}
      describe={(b) => b.timeZone}
      blank={{
        name: '',
        legalEntityId: usable[0]?.id ?? '',
        timeZone: 'Asia/Kolkata',
        address: '',
        latitude: '',
        longitude: '',
        radiusM: '100',
        ...offsToForm([{ dayOfWeek: 7, weeks: [1, 2, 3, 4, 5], halfDay: false }]),
        weeklyOffsFrom: '',
      }}
      toForm={(b) => ({
        name: b.name,
        legalEntityId: b.legalEntityId,
        timeZone: b.timeZone,
        address: b.address ?? '',
        latitude: b.latitude?.toString() ?? '',
        longitude: b.longitude?.toString() ?? '',
        radiusM: String(b.radiusM),
        ...offsToForm(b.weeklyOffs),
        weeklyOffsFrom: '',
      })}
      fields={(_, editing) => [
        { name: 'name', label: t('setup.name'), required: true },
        {
          name: 'legalEntityId',
          label: t('setup.branch.legalCompany'),
          type: 'select',
          required: true,
          options: entities.data
            .filter((e) => e.active || e.id === editing?.legalEntityId)
            .map((e) => ({ value: e.id, label: e.name })),
        },
        {
          name: 'timeZone',
          label: t('setup.branch.timeZone'),
          type: 'select',
          options: reference.data.timeZones.map((zone) => ({ value: zone, label: zone })),
        },
        { name: 'address', label: t('setup.address'), type: 'textarea' },
        { name: 'latitude', label: t('setup.branch.latitude'), type: 'number' },
        { name: 'longitude', label: t('setup.branch.longitude'), type: 'number' },
        { name: 'radiusM', label: t('setup.branch.radius'), type: 'number' },
      ]}
      extra={(form, editing) => <WeeklyOffFields form={form} branch={editing} />}
      save={(item, v) => {
        const body = {
          name: v.name,
          legalEntityId: v.legalEntityId,
          timeZone: v.timeZone,
          address: optional(v.address),
          latitude: number(v.latitude),
          longitude: number(v.longitude),
          radiusM: number(v.radiusM),
          weeklyOffs: formToOffs(v),
          weeklyOffsFrom: item ? optional(v.weeklyOffsFrom) : undefined,
          version: item?.version,
        }
        return item
          ? api.PUT('/api/v1/organization/branches/{id}', { params: { path: { id: item.id } }, body })
          : api.POST('/api/v1/organization/branches', { body })
      }}
      setActive={(id, active) =>
        api.POST('/api/v1/organization/branches/{id}/active', { params: { path: { id } }, body: { active } })
      }
    />
  )
}

/** Who leads the department: decides when an approval step goes to the department head. */
function HeadField({ form }: { form: UseFormReturn<FormValues> }) {
  const { t } = useTranslation()
  const [headId, headName] = useWatch({ control: form.control, name: ['headId', 'headName'] })
  return (
    <div className="flex flex-col gap-1.5">
      <PersonSearch
        label={t('setup.department.head')}
        value={headId}
        valueLabel={headName}
        emptyLabel={t('setup.department.noHead')}
        onChange={(id, name) => {
          form.setValue('headId', id)
          form.setValue('headName', name)
        }}
      />
      <p className="text-xs text-muted-foreground">{t('setup.department.headHint')}</p>
    </div>
  )
}

export function Departments() {
  const { t } = useTranslation()
  const all = useQuery({
    queryKey: ['organization', 'departments'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/organization/departments')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const nameOf = (id?: string) => all.data?.find((d) => d.id === id)?.name

  return (
    <RecordPanel<components['schemas']['DepartmentView']>
      resource="departments"
      title={t('setup.tabs.departments')}
      description={t('setup.about.departments')}
      tools={
        <>
          <ExportButton report="departments" permission="organization.view" />
          <ImportButton kind="departments" label={t('setup.tabs.departments')} />
        </>
      }
      list={() => api.GET('/api/v1/organization/departments')}
      describe={(d) =>
        [d.parentId && t('setup.department.under', { name: nameOf(d.parentId) }), d.headName && t('setup.department.ledBy', { name: d.headName })].filter(Boolean).join(' · ')
      }
      blank={{ name: '', parentId: '', headId: '', headName: '' }}
      toForm={(d) => ({ name: d.name, parentId: d.parentId ?? '', headId: d.headId ?? '', headName: d.headName ?? '' })}
      extra={(form) => <HeadField form={form} />}
      fields={(_, editing) => [
        { name: 'name', label: t('setup.name'), required: true },
        {
          name: 'parentId',
          label: t('setup.department.parent'),
          type: 'select',
          options: [
            { value: '', label: t('setup.department.none') },
            ...(all.data ?? []).filter((d) => d.id !== editing?.id).map((d) => ({ value: d.id, label: d.name })),
          ],
        },
      ]}
      save={(item, v) => {
        const body = { name: v.name, parentId: optional(v.parentId), headId: optional(v.headId), version: item?.version }
        return item
          ? api.PUT('/api/v1/organization/departments/{id}', { params: { path: { id: item.id } }, body })
          : api.POST('/api/v1/organization/departments', { body })
      }}
      setActive={(id, active) =>
        api.POST('/api/v1/organization/departments/{id}/active', { params: { path: { id } }, body: { active } })
      }
    />
  )
}

export type ListKind = 'designations' | 'grades' | 'employee_categories' | 'employment_types'

const tabOf: Record<ListKind, string> = {
  designations: 'job-titles',
  grades: 'grades',
  employee_categories: 'categories',
  employment_types: 'employment-types',
}

export function SimpleList({ kind }: { kind: ListKind }) {
  const { t } = useTranslation()
  return (
    <RecordPanel<components['schemas']['ListItemView']>
      key={kind}
      resource={kind}
      title={t(`setup.tabs.${tabOf[kind]}`)}
      description={t(`setup.about.${tabOf[kind]}`)}
      tools={
        kind === 'designations' || kind === 'grades' ? (
          <>
            <ExportButton report={kind === 'grades' ? 'grades' : 'job-titles'} permission="organization.view" />
            <ImportButton kind={kind === 'grades' ? 'grades' : 'job-titles'} label={t(`setup.tabs.${tabOf[kind]}`)} />
          </>
        ) : undefined
      }
      list={() => api.GET('/api/v1/organization/lists/{kind}', { params: { path: { kind } } })}
      blank={{ name: '', sortOrder: '0' }}
      toForm={(i) => ({ name: i.name, sortOrder: String(i.sortOrder) })}
      fields={() => [
        { name: 'name', label: t('setup.name'), required: true },
        ...(kind === 'grades' ? [{ name: 'sortOrder', label: t('setup.order'), type: 'number' } as const] : []),
      ]}
      save={(item, v) => {
        const body = { name: v.name, sortOrder: Number(v.sortOrder) || 0, version: item?.version }
        return item
          ? api.PUT('/api/v1/organization/lists/{kind}/{id}', { params: { path: { kind, id: item.id } }, body })
          : api.POST('/api/v1/organization/lists/{kind}', { params: { path: { kind } }, body })
      }}
      setActive={(id, active) =>
        api.POST('/api/v1/organization/lists/{kind}/{id}/active', { params: { path: { kind, id } }, body: { active } })
      }
    />
  )
}
