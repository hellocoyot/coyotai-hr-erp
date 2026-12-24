import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import { useCan } from '../tenancy/useCompanies'

const LINKS: Record<string, string> = {
  legalCompany: '/setup/legal-companies',
  branch: '/setup/branches',
  department: '/setup/departments',
  settings: '/setup/settings',
  people: '/setup/people',
}

/** "Get started" list on the home page for the people who set the company up. */
export function SetupChecklist() {
  const { t } = useTranslation()
  const canEdit = useCan('organization.edit')
  const queryClient = useQueryClient()
  const checklist = useQuery({
    queryKey: ['company-checklist'],
    enabled: canEdit,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/company/checklist')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const hide = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST('/api/v1/company/checklist/hidden', { body: { hidden: true } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['company-checklist'] }),
    onError: () => toast.error(t('error.unknown')),
  })

  if (!checklist.data || checklist.data.hidden) return null
  const { items } = checklist.data
  const done = items.filter((item) => item.done).length
  const complete = done === items.length

  return (
    <Card className="gap-4 p-5">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{complete ? t('company.checklist.complete') : t('company.checklist.title')}</h2>
          <p className="text-sm text-muted-foreground">
            {complete ? t('company.checklist.completeAbout') : t('company.checklist.about', { done, total: items.length })}
          </p>
        </div>
        <Button variant="ghost" size="sm" disabled={hide.isPending} onClick={() => hide.mutate()}>
          {t('company.checklist.hide')}
        </Button>
      </div>
      <div
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={items.length}
        aria-valuenow={done}
        aria-label={t('company.checklist.progress')}
        className="h-2 overflow-hidden rounded-full bg-secondary"
      >
        <div className="h-full bg-primary transition-all" style={{ width: `${(done / items.length) * 100}%` }} />
      </div>
      <ol className="grid gap-2 text-sm sm:grid-cols-2 lg:grid-cols-1 xl:grid-cols-3">
        {items.map((item, index) => (
          <li key={item.code}>
            <Link
              to={LINKS[item.code]}
              className={`flex h-full items-center gap-3 rounded-lg border px-3 py-2.5 transition-colors hover:border-primary/40 hover:bg-accent/60 ${item.done ? 'text-muted-foreground' : 'font-semibold'}`}
            >
              <span
                aria-hidden
                className={`grid size-7 shrink-0 place-items-center rounded-full text-xs font-bold ${item.done ? 'bg-success-soft text-success' : 'bg-highlight text-highlight-foreground'}`}
              >
                {item.done ? <Check className="size-4" /> : index + 1}
              </span>
              {t(`company.checklist.items.${item.code}`)}
              <span className="sr-only">{item.done ? t('company.checklist.done') : t('company.checklist.todo')}</span>
            </Link>
          </li>
        ))}
      </ol>
    </Card>
  )
}
