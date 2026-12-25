import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { MapPin, UserCheck } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { CheckField, controlClass } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import type { components } from '../../api/schema'
import { PersonSearch } from '../employee/PersonSearch'

type Rule = components['schemas']['PunchRuleView']

/** Setup → Punching rules: what each branch asks for when someone punches, and who is exempt from GPS. */
export function PunchRulesSetup() {
  const { t } = useTranslation()
  const rules = useQuery({
    queryKey: ['punch-rules'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/punch-rules')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  return (
    <>
      <PageHeader title={t('setup.tabs.punch-rules')} description={t('time.punch.rules.about')} />
      {rules.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {rules.isError && <p role="alert">{t('error.unknown')}</p>}
      {rules.isSuccess && rules.data.length === 0 && <p className="text-sm text-muted-foreground">{t('time.punch.rules.noBranches')}</p>}
      {rules.isSuccess && rules.data.length > 0 && (
        <div className="grid items-start gap-5 xl:grid-cols-2">
          {rules.data.map((rule) => (
            <RuleCard key={`${rule.locationId}-${rule.version}`} rule={rule} />
          ))}
        </div>
      )}
      {rules.isSuccess && <Exemptions />}
    </>
  )
}

function RuleCard({ rule }: { rule: Rule }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [gps, setGps] = useState(rule.gpsRequired)
  const [computer, setComputer] = useState(rule.computerAllowed)
  const [networks, setNetworks] = useState(rule.officeNetworks)
  const [problem, setProblem] = useState('')
  const changed = gps !== rule.gpsRequired || computer !== rule.computerAllowed || networks.trim() !== rule.officeNetworks
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/punch-rules/{locationId}', {
        params: { path: { locationId: rule.locationId } },
        body: { gpsRequired: gps, computerAllowed: computer, officeNetworks: networks },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      setProblem('')
      toast.success(t('time.punch.rules.saved'))
      await queryClient.invalidateQueries({ queryKey: ['punch-rules'] })
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  return (
    <SectionCard
      icon={MapPin}
      className={rule.active ? undefined : 'opacity-60'}
      title={rule.name}
      action={!rule.active && <Badge variant="outline">{t('setup.off')}</Badge>}
      footer={
        <>
          <Button disabled={!changed || save.isPending} onClick={() => save.mutate()}>
            {t('setup.save')}
          </Button>
          {problem && (
            <p role="alert" className="min-w-0 flex-1 text-sm text-destructive">
              {problem}
            </p>
          )}
        </>
      }
    >
      <CheckField
        label={t('time.punch.rules.gps', { metres: rule.radiusMetres })}
        hint={rule.hasPlace ? t('time.punch.rules.gpsHint') : t('time.punch.rules.noPlace')}
        checked={gps}
        disabled={!rule.hasPlace && !gps}
        onChange={(e) => setGps(e.target.checked)}
      />
      <CheckField label={t('time.punch.rules.computer')} hint={t('time.punch.rules.computerHint')} checked={computer} onChange={(e) => setComputer(e.target.checked)} />
      {computer && (
        <div className="flex flex-col gap-1.5">
          <label htmlFor={`net-${rule.locationId}`} className="text-sm font-medium">
            {t('time.punch.rules.networks')}
          </label>
          <textarea id={`net-${rule.locationId}`} rows={3} className={controlClass} value={networks} placeholder="203.0.113.7&#10;198.51.100.0/24" onChange={(e) => setNetworks(e.target.value)} />
          <p className="text-sm text-muted-foreground">{t('time.punch.rules.networksHint')}</p>
        </div>
      )}
    </SectionCard>
  )
}

function Exemptions() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [person, setPerson] = useState({ id: '', label: '' })
  const exempt = useQuery({
    queryKey: ['punch-exemptions'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/punch-exemptions')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const change = useMutation({
    mutationFn: async (p: { id: string; exempt: boolean }) => {
      const { error, response } = await api.PUT('/api/v1/punch-exemptions/{employeeId}', { params: { path: { employeeId: p.id } }, body: { exempt: p.exempt } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => {
      setPerson({ id: '', label: '' })
      toast.success(t('time.punch.rules.saved'))
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['punch-exemptions'] }),
  })
  return (
    <SectionCard
      icon={UserCheck}
      title={t('time.punch.rules.exemptTitle')}
      about={t('time.punch.rules.exemptAbout')}
      footer={
        <Button disabled={!person.id || change.isPending} onClick={() => change.mutate({ id: person.id, exempt: true })}>
          {t('time.punch.rules.exemptAddButton')}
        </Button>
      }
    >
      {exempt.isSuccess && exempt.data.length === 0 && <p className="text-sm text-muted-foreground">{t('time.punch.rules.exemptNone')}</p>}
      {exempt.isSuccess && exempt.data.length > 0 && (
        <ul className="divide-y rounded-lg border">
          {exempt.data.map((e) => (
            <li key={e.employeeId} className="flex items-center justify-between gap-3 px-3.5 py-2.5">
              <span className="min-w-0 text-sm font-medium break-words">
                {e.name} <span className="font-normal text-muted-foreground">{e.number}</span>
              </span>
              <Button size="sm" variant="ghost" disabled={change.isPending} onClick={() => change.mutate({ id: e.employeeId, exempt: false })}>
                {t('time.punch.rules.exemptRemove')}
              </Button>
            </li>
          ))}
        </ul>
      )}
      <PersonSearch label={t('time.punch.rules.exemptAdd')} value={person.id} valueLabel={person.label} onChange={(id, label) => setPerson({ id, label })} />
    </SectionCard>
  )
}
