import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Building2, ChevronRight, Plus, Search } from 'lucide-react'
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
import { EmptyState } from '../../components/EmptyState'
import { controlClass, Field, SelectField } from '../../components/Form'
import { FormFooter } from '../../components/FormFooter'
import { IconTile } from '../../components/IconTile'
import { PageHeader } from '../../components/PageHeader'
import { Pager } from '../../components/Pager'
import { useSettled } from '../../components/useSettled'
import { useMe } from '../identity/useMe'
import { failure, usePlans } from './usePlatform'
import { cn } from 'cn'

const SIZE = 25

/** The columns on a wide screen, shared by the headings and the lines. */
const COLUMNS = 'gap-x-5 md:grid-cols-[minmax(0,2fr)_minmax(0,1.3fr)_6rem_6rem]'

export function StatusBadge({ status }: { status: string }) {
  const { t } = useTranslation()
  return (
    <Badge variant={status === 'ACTIVE' ? 'success' : status === 'SUSPENDED' ? 'warning' : 'outline'}>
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
      className="flex flex-1 flex-col gap-4 px-5 pb-6"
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
      <div className="mt-2 border-t pt-5">
        <h3 className="font-semibold">{t('platform.firstAdmin')}</h3>
        <p className="mt-0.5 text-sm text-muted-foreground">{t('platform.firstAdminHint')}</p>
      </div>
      <Field label={t('access.fullName')} value={adminName} onChange={(e) => setAdminName(e.target.value)} />
      <Field label={t('fields.email')} type="email" value={adminEmail} onChange={(e) => setAdminEmail(e.target.value)} />
      <FormFooter
        busy={create.isPending || !chosenPlan}
        close={done}
        submit={t('platform.createCompany')}
        problem={create.isError ? t(`error.${create.error.message}`, t('error.check')) : undefined}
      />
    </form>
  )
}

/** Platform → Companies: every client company in one list; a line opens the company. */
export function CompaniesPage() {
  const { t, i18n } = useTranslation()
  const admin = useMe().data?.platformAdmin === true
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const wanted = useSettled(search.trim())
  const [creating, setCreating] = useState(false)
  const plans = usePlans()
  const companies = useQuery({
    queryKey: ['platform', 'companies', wanted, status, page],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/companies', { params: { query: { search: wanted, status, page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
    placeholderData: keepPreviousData,
  })
  const day = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium' })

  return (
    <>
      <PageHeader
        title={t('platform.companies')}
        description={t('platform.companiesAbout')}
        action={
          admin && (
            <PlainButton className="max-sm:w-full" onClick={() => setCreating(true)}>
              <Plus aria-hidden />
              {t('platform.newCompany')}
            </PlainButton>
          )
        }
      />
      <Card className="gap-0 overflow-hidden py-0">
        <div className="flex flex-wrap gap-3 border-b p-4 sm:px-5">
          <div className="relative min-w-0 flex-1 max-sm:basis-full">
            <Search aria-hidden className="pointer-events-none absolute start-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              type="search"
              className="ps-9"
              aria-label={t('platform.search')}
              placeholder={t('platform.search')}
              value={search}
              onChange={(e) => {
                setSearch(e.target.value)
                setPage(0)
              }}
            />
          </div>
          <select
            aria-label={t('platform.statusFilter')}
            className={cn(controlClass, 'w-auto max-sm:flex-1')}
            value={status}
            onChange={(e) => {
              setStatus(e.target.value)
              setPage(0)
            }}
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
          <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2 p-4 sm:p-5">
            {[1, 2, 3].map((row) => (
              <Skeleton key={row} className="h-14 w-full" />
            ))}
          </div>
        )}
        {companies.isError && <p role="alert" className="p-5">{t('error.unknown')}</p>}
        {companies.isSuccess && companies.data.items.length === 0 && (
          <div className="p-5">
            <EmptyState icon={Building2}>{t('platform.noCompanies')}</EmptyState>
          </div>
        )}
        {companies.isSuccess && companies.data.items.length > 0 && (
          <>
            <div aria-hidden className={`hidden border-b bg-muted/70 py-2.5 ps-5 pe-14 text-xs font-semibold text-muted-foreground md:grid ${COLUMNS}`}>
              <span>{t('platform.company')}</span>
              <span>{t('platform.plan')}</span>
              <span>{t('platform.peopleLabel')}</span>
              <span>{t('platform.statusFilter')}</span>
            </div>
            <ul aria-label={t('platform.companies')} className="divide-y">
              {companies.data.items.map((company) => {
                const plan = plans.data?.find((p) => p.id === company.planId)?.name
                return (
                  <li key={company.id}>
                    <Link to={`/platform/companies/${company.id}`} className="group flex items-center gap-5 px-4 py-3.5 text-sm transition-colors hover:bg-accent/50 focus-visible:bg-accent/50 focus-visible:outline-none sm:px-5">
                      <div className={`grid min-w-0 flex-1 grid-cols-[minmax(0,1fr)_auto] items-center gap-y-1 ${COLUMNS}`}>
                        <div className="flex min-w-0 items-center gap-3.5">
                          <IconTile icon={Building2} />
                          <div className="min-w-0">
                            <p className="text-base leading-snug font-semibold break-words group-hover:underline group-hover:underline-offset-4">{company.name}</p>
                            <p className="text-muted-foreground max-md:hidden">{t('platform.createdOn', { date: day.format(new Date(company.createdAt)) })}</p>
                            <p className="break-words text-muted-foreground md:hidden">
                              {[plan, t('platform.people', { count: company.people })].filter(Boolean).join(' · ')}
                            </p>
                          </div>
                        </div>
                        <p className="min-w-0 break-words max-md:hidden">{plan}</p>
                        <p className="tabular-nums max-md:hidden">{company.people}</p>
                        <div>
                          <StatusBadge status={company.status} />
                        </div>
                      </div>
                      <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground max-sm:hidden rtl:rotate-180" />
                    </Link>
                  </li>
                )
              })}
            </ul>
          </>
        )}
        {companies.isSuccess && <Pager page={page} pages={Math.ceil(companies.data.total / SIZE)} onPage={setPage} />}
      </Card>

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
