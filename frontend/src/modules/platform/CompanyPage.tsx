import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Ban, CircleAlert, Eye, Package, Pause, Pencil, Play, UsersRound } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, SelectField, TextareaField } from '../../components/Form'
import { FormFooter } from '../../components/FormFooter'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import { useMe } from '../identity/useMe'
import { StatusBadge } from './CompaniesPage'
import { ModuleChecklist } from './ModuleChecklist'
import { PersonName } from './PersonName'
import { failure, useModuleCodes, usePlans } from './usePlatform'

/** "View as" is switched off (owner's decision, 2026-12-18); the server refuses it too. */
const VIEW_AS_AVAILABLE = false

type Detail = components['schemas']['Detail']

function useAction(id: string, run: () => Promise<{ error?: unknown; response: Response }>, message: string) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async () => {
      const { error, response } = await run()
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t(message))
      await queryClient.invalidateQueries({ queryKey: ['platform'] })
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    meta: { id },
  })
}

function EditForm({ detail, done }: { detail: Detail; done: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const plans = usePlans().data ?? []
  const codes = useModuleCodes().data ?? []
  const { company } = detail
  const [name, setName] = useState(company.name)
  const [planId, setPlanId] = useState(company.planId)
  const [limit, setLimit] = useState(company.employeeLimit ? String(company.employeeLimit) : '')
  const [modules, setModules] = useState(new Set(detail.modules))
  const save = useMutation({
    mutationFn: async () => {
      const number = Number(limit)
      const { error, response } = await api.PUT('/api/platform/v1/companies/{id}', {
        params: { path: { id: company.id } },
        body: { name, planId, employeeLimit: number > 0 ? number : undefined, modules: [...modules], version: company.version },
      })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t('setup.saved'))
      await queryClient.invalidateQueries({ queryKey: ['platform'] })
      done()
    },
  })
  const usable = plans.filter((plan) => plan.active || plan.id === company.planId)

  return (
    <form
      noValidate
      className="flex flex-1 flex-col gap-4 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <Field label={t('platform.companyName')} value={name} onChange={(e) => setName(e.target.value)} />
      <SelectField label={t('platform.plan')} value={planId} onChange={(e) => setPlanId(e.target.value)}>
        {usable.map((plan) => (
          <option key={plan.id} value={plan.id}>
            {plan.name}
          </option>
        ))}
      </SelectField>
      <Field label={t('platform.limitLabel')} inputMode="numeric" value={limit} onChange={(e) => setLimit(e.target.value)} />
      <ModuleChecklist
        codes={codes}
        selected={modules}
        onChange={(code, on) => {
          const next = new Set(modules)
          if (on) next.add(code)
          else next.delete(code)
          setModules(next)
        }}
      />
      <FormFooter busy={save.isPending} close={done} problem={save.isError ? t(`error.${save.error.message}`, t('error.check')) : undefined} />
    </form>
  )
}

export function CompanyPage() {
  const { t, i18n } = useTranslation()
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const admin = useMe().data?.platformAdmin === true
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const [closing, setClosing] = useState(false)
  const [typed, setTyped] = useState('')
  const [viewing, setViewing] = useState(false)
  const [reason, setReason] = useState('')
  const detail = useQuery({
    queryKey: ['platform', 'company', id],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/companies/{id}', { params: { path: { id } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const setStatus = (status: string) =>
    api.POST('/api/platform/v1/companies/{id}/status', { params: { path: { id } }, body: { status } })
  const suspend = useAction(id, () => setStatus('SUSPENDED'), 'platform.suspended')
  const reactivate = useAction(id, () => setStatus('ACTIVE'), 'platform.reactivated')
  const close = useAction(id, () => setStatus('CLOSED'), 'platform.closed')
  const startViewing = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/platform/v1/support/sessions', { body: { companyId: id, reason } })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      setViewing(false)
      setReason('')
      await queryClient.resetQueries({ predicate: (query) => query.queryKey[0] !== 'me' })
      void navigate('/')
    },
  })

  if (detail.isPending) return <Skeleton className="h-40 w-full" />
  if (detail.isError) return <p role="alert">{t('error.unknown')}</p>
  const { company } = detail.data
  const closed = company.status === 'CLOSED'
  const canChange = admin && !closed
  const created = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium' }).format(new Date(company.createdAt))

  return (
    <>
      <PageHeader
        title={company.name}
        description={t('platform.createdOn', { date: created })}
        action={
          <div className="flex flex-wrap gap-2">
            {VIEW_AS_AVAILABLE && (
              <PlainButton variant="outline" onClick={() => setViewing(true)}>
                <Eye aria-hidden />
                {t('platform.viewAs')}
              </PlainButton>
            )}
            {canChange && (
              <PlainButton variant="outline" onClick={() => setEditing(true)}>
                <Pencil aria-hidden />
                {t('platform.edit')}
              </PlainButton>
            )}
            {admin && company.status === 'ACTIVE' && (
              <PlainButton variant="outline" disabled={suspend.isPending} onClick={() => suspend.mutate()}>
                <Pause aria-hidden />
                {t('platform.suspend')}
              </PlainButton>
            )}
            {admin && company.status === 'SUSPENDED' && (
              <PlainButton disabled={reactivate.isPending} onClick={() => reactivate.mutate()}>
                <Play aria-hidden />
                {t('platform.reactivate')}
              </PlainButton>
            )}
            {canChange && (
              <PlainButton variant="ghost" className="text-destructive" onClick={() => setClosing(true)}>
                <Ban aria-hidden />
                {t('platform.close')}
              </PlainButton>
            )}
          </div>
        }
      />
      <Link to="/platform/companies" className="-order-1 -mb-2 inline-flex w-fit items-center gap-1.5 text-sm font-medium text-muted-foreground hover:text-foreground">
        <ArrowLeft aria-hidden className="size-4 rtl:rotate-180" />
        {t('platform.backToCompanies')}
      </Link>

      {company.status !== 'ACTIVE' && (
        <p className={`flex items-start gap-3 rounded-xl px-4 py-3.5 text-sm font-medium sm:px-5 ${closed ? 'bg-secondary text-foreground' : 'bg-warning-soft text-warning'}`}>
          <CircleAlert aria-hidden className="size-5 shrink-0" />
          {t(closed ? 'platform.closedNote' : 'platform.suspendedNote')}
        </p>
      )}

      <SectionCard icon={Package} title={t('platform.planAndModules')} about={t('platform.planAndModulesAbout')}>
        <dl className="grid grid-cols-2 gap-x-4 gap-y-5 text-sm sm:grid-cols-4">
          {(
            [
              ['statusFilter', <StatusBadge key="status" status={company.status} />],
              ['plan', detail.data.planName],
              ['employeeLimit', company.employeeLimit ?? t('platform.noLimit')],
              ['peopleLabel', company.people],
            ] as const
          ).map(([label, value]) => (
            <div key={label} className="min-w-0">
              <dt className="text-muted-foreground">{t(`platform.${label}`)}</dt>
              <dd className="mt-1 text-base font-semibold break-words">{value}</dd>
            </div>
          ))}
        </dl>
        <div className="border-t pt-4">
          <h3 className="mb-2.5 text-sm font-semibold">{t('platform.modules')}</h3>
          <div className="flex flex-wrap gap-1.5">
            {detail.data.modules.length === 0 && <span className="text-sm text-muted-foreground">{t('platform.noModules')}</span>}
            {detail.data.modules.map((code) => (
              <Badge key={code} variant="secondary">
                {t(`modules.${code}`)}
              </Badge>
            ))}
          </div>
        </div>
      </SectionCard>

      <SectionCard icon={UsersRound} title={t('platform.peopleLabel')} about={t('platform.peopleAbout')} padded={false}>
        {detail.data.people.length === 0 && <p className="p-5 text-sm text-muted-foreground">{t('setup.empty')}</p>}
        <ul className="divide-y">
          {detail.data.people.map((person) => (
            <li key={person.id} className="flex items-center gap-3 px-4 py-3 transition-colors hover:bg-muted/50 sm:px-5">
              <PersonName name={person.fullName} email={person.email} off={person.status !== 'ACTIVE'} />
              <Badge variant={person.status === 'ACTIVE' ? 'success' : 'outline'}>
                {t(person.status === 'ACTIVE' ? 'access.active' : 'access.removed')}
              </Badge>
            </li>
          ))}
        </ul>
      </SectionCard>

      <Sheet open={editing} onOpenChange={setEditing}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('platform.edit')}</SheetTitle>
          </SheetHeader>
          {editing && <EditForm detail={detail.data} done={() => setEditing(false)} />}
        </SheetContent>
      </Sheet>

      <Sheet open={viewing} onOpenChange={setViewing}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md">
          <SheetHeader>
            <SheetTitle>{t('platform.viewAsTitle', { name: company.name })}</SheetTitle>
            <p className="text-sm text-muted-foreground">{t('platform.viewAsAbout')}</p>
          </SheetHeader>
          <form
            noValidate
            className="flex flex-col gap-4 px-5 pb-6"
            onSubmit={(event) => {
              event.preventDefault()
              startViewing.mutate()
            }}
          >
            <TextareaField label={t('platform.reason')} value={reason} onChange={(e) => setReason(e.target.value)} />
            {startViewing.isError && (
              <p role="alert" className="text-sm text-destructive">
                {t(`error.${startViewing.error.message}`, t('error.unknown'))}
              </p>
            )}
            <Button busy={startViewing.isPending}>{t('platform.startViewing')}</Button>
          </form>
        </SheetContent>
      </Sheet>

      <AlertDialog open={closing} onOpenChange={(open) => { setClosing(open); setTyped('') }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('platform.closeTitle', { name: company.name })}</AlertDialogTitle>
            <AlertDialogDescription>{t('platform.closeText')}</AlertDialogDescription>
          </AlertDialogHeader>
          <Input aria-label={t('platform.typeName')} placeholder={company.name} value={typed} onChange={(e) => setTyped(e.target.value)} />
          <AlertDialogFooter>
            <AlertDialogCancel>{t('setup.cancel')}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" disabled={typed.trim() !== company.name} onClick={() => close.mutate()}>
              {t('platform.close')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
