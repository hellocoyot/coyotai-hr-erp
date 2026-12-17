import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { Button, Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { useMe } from '../identity/useMe'
import { failure, usePlans } from './usePlatform'

export function StatusBadge({ status }: { status: string }) {
  const { t } = useTranslation()
  const style =
    status === 'ACTIVE'
      ? 'border-primary/30 text-primary'
      : status === 'SUSPENDED'
        ? 'border-amber-500/40 text-amber-700'
        : 'text-muted-foreground'
  return (
    <Badge variant="outline" className={style}>
      {t(`platform.status.${status}`)}
    </Badge>
  )
}

function NewCompany({ done }: { done: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const plans = usePlans()
  const usable = plans.data?.filter((plan) => plan.active) ?? []
  const [name, setName] = useState('')
  const [planId, setPlanId] = useState('')
  const [limit, setLimit] = useState<string | null>(null)
  const [adminName, setAdminName] = useState('')
  const [adminEmail, setAdminEmail] = useState('')
  const chosenPlan = usable.find((plan) => plan.id === planId) ?? usable[0]
  const shownLimit = limit ?? (chosenPlan?.employeeLimit ? String(chosenPlan.employeeLimit) : '')

  const create = useMutation({
    mutationFn: async () => {
      const number = Number(shownLimit)
      const { error, response } = await api.POST('/api/platform/v1/companies', {
        body: {
          name,
          planId: chosenPlan!.id,
          employeeLimit: number > 0 ? number : undefined,
          adminName,
          adminEmail,
        },
      })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t('platform.created'))
      await queryClient.invalidateQueries({ queryKey: ['platform'] })
      done()
    },
  })

  return (
    <form
      noValidate
      className="flex flex-col gap-4 px-4 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        if (chosenPlan) create.mutate()
      }}
    >
      <Field label={t('platform.companyName')} value={name} onChange={(e) => setName(e.target.value)} />
      <SelectField label={t('platform.plan')} value={chosenPlan?.id ?? ''} onChange={(e) => { setPlanId(e.target.value); setLimit(null) }}>
        {usable.map((plan) => (
          <option key={plan.id} value={plan.id}>
            {plan.name}
          </option>
        ))}
      </SelectField>
      <Field
        label={t('platform.limitLabel')}
        inputMode="numeric"
        value={shownLimit}
        onChange={(e) => setLimit(e.target.value)}
      />
      <p className="text-sm font-medium">{t('platform.firstAdmin')}</p>
      <Field label={t('access.fullName')} value={adminName} onChange={(e) => setAdminName(e.target.value)} />
      <Field label={t('fields.email')} type="email" value={adminEmail} onChange={(e) => setAdminEmail(e.target.value)} />
      <p className="text-sm text-muted-foreground">{t('platform.firstAdminHint')}</p>
      {create.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${create.error.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={create.isPending || !chosenPlan}>{t('platform.createCompany')}</Button>
    </form>
  )
}

export function CompaniesPage() {
  const { t } = useTranslation()
  const admin = useMe().data?.platformAdmin === true
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('')
  const [creating, setCreating] = useState(false)
  const plans = usePlans()
  const companies = useQuery({
    queryKey: ['platform', 'companies', search, status],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/companies', { params: { query: { search, status } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })

  return (
    <>
      <PageHeader
        title={t('platform.companies')}
        description={t('platform.companiesAbout')}
        action={
          admin && (
          <PlainButton onClick={() => setCreating(true)}>
            <Plus />
            {t('platform.newCompany')}
          </PlainButton>
          )
        }
      />
      <div className="flex flex-wrap gap-2">
        <Input
          type="search"
          className="max-w-sm bg-background"
          aria-label={t('platform.search')}
          placeholder={t('platform.search')}
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        <select
          aria-label={t('platform.statusFilter')}
          className="rounded-md border border-input bg-background px-3 py-2 text-sm"
          value={status}
          onChange={(e) => setStatus(e.target.value)}
        >
          <option value="">{t('platform.allStatuses')}</option>
          {['ACTIVE', 'SUSPENDED', 'CLOSED'].map((s) => (
            <option key={s} value={s}>
              {t(`platform.status.${s}`)}
            </option>
          ))}
        </select>
      </div>

      {companies.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-14 w-full" />
          ))}
        </div>
      )}
      {companies.isError && <p role="alert">{t('error.unknown')}</p>}
      {companies.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {companies.data.items.length === 0 && (
            <p className="p-8 text-center text-muted-foreground">{t('platform.noCompanies')}</p>
          )}
          <ul className="divide-y">
            {companies.data.items.map((company) => (
              <li key={company.id}>
                <Link to={`/platform/companies/${company.id}`} className="flex items-center justify-between gap-3 px-4 py-3 hover:bg-secondary">
                  <div className="min-w-0">
                    <p className="font-medium break-words">{company.name}</p>
                    <p className="text-sm text-muted-foreground">
                      {[plans.data?.find((p) => p.id === company.planId)?.name, t('platform.people', { count: company.people })]
                        .filter(Boolean)
                        .join(' · ')}
                    </p>
                  </div>
                  <StatusBadge status={company.status} />
                </Link>
              </li>
            ))}
          </ul>
        </Card>
      )}

      <Sheet open={creating} onOpenChange={setCreating}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md">
          <SheetHeader>
            <SheetTitle>{t('platform.newCompany')}</SheetTitle>
            <SheetDescription>{t('platform.newCompanyAbout')}</SheetDescription>
          </SheetHeader>
          {creating && <NewCompany done={() => setCreating(false)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
