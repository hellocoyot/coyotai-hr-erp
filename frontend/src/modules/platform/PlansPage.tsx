import { Package } from 'lucide-react'
import { useWatch } from 'react-hook-form'
import type { UseFormReturn } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Badge } from '@/components/ui/badge'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { type FormValues, RecordPanel } from '../organization/RecordPanel'
import { useMe } from '../identity/useMe'
import { ModuleChecklist } from './ModuleChecklist'
import { useModuleCodes } from './usePlatform'

type Plan = components['schemas']['Plan']

function Modules({ form, codes }: { form: UseFormReturn<FormValues>; codes: string[] }) {
  const values = useWatch({ control: form.control }) as FormValues
  const selected = new Set(codes.filter((code) => values[`mod_${code}`] === 'yes'))
  return (
    <ModuleChecklist
      codes={codes}
      selected={selected}
      onChange={(code, on) => form.setValue(`mod_${code}`, on ? 'yes' : '')}
    />
  )
}

export function PlansPage() {
  const { t } = useTranslation()
  const codes = useModuleCodes().data
  const admin = useMe().data?.platformAdmin === true
  if (!codes) return null
  const chosen = (values: FormValues) => codes.filter((code) => values[`mod_${code}`] === 'yes')

  return (
    <RecordPanel<Plan>
      resource="platform-plans"
      title={t('platform.plans')}
      description={t('platform.plansAbout')}
      allow={admin}
      addLabel={t('platform.newPlan')}
      list={async () => {
        const result = await api.GET('/api/platform/v1/plans')
        return { data: result.data && { items: result.data } }
      }}
      icon={Package}
      roomy
      describe={(plan) => (
        <>
          {[
            t('platform.moduleCount', { count: plan.modules.length }),
            plan.employeeLimit ? t('platform.upTo', { count: plan.employeeLimit }) : t('platform.noLimit'),
          ].join(' · ')}
          <span className="mt-2.5 flex flex-wrap gap-1.5">
            {codes.filter((code) => plan.modules.includes(code)).map((code) => (
              <Badge key={code} variant="secondary">
                {t(`modules.${code}`)}
              </Badge>
            ))}
          </span>
        </>
      )}
      blank={{ name: '', employeeLimit: '', ...Object.fromEntries(codes.map((c) => [`mod_${c}`, ''])) }}
      toForm={(plan) => ({
        name: plan.name,
        employeeLimit: plan.employeeLimit ? String(plan.employeeLimit) : '',
        ...Object.fromEntries(codes.map((c) => [`mod_${c}`, plan.modules.includes(c) ? 'yes' : ''])),
      })}
      fields={() => [
        { name: 'name', label: t('setup.name'), required: true },
        { name: 'employeeLimit', label: t('platform.limitLabel'), type: 'number' },
      ]}
      extra={(form) => <Modules form={form} codes={codes} />}
      save={(plan, values) => {
        const limit = Number(values.employeeLimit)
        const body = {
          name: values.name,
          employeeLimit: limit > 0 ? limit : undefined,
          modules: chosen(values),
          version: plan?.version,
        }
        return plan
          ? api.PUT('/api/platform/v1/plans/{id}', { params: { path: { id: plan.id } }, body: { ...body, version: plan.version } })
          : api.POST('/api/platform/v1/plans', { body })
      }}
      setActive={(id, active) =>
        api.POST('/api/platform/v1/plans/{id}/active', { params: { path: { id } }, body: { active } })
      }
    />
  )
}
