import { useQuery } from '@tanstack/react-query'
import { Banknote, Pencil } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api } from '../../api/client'
import { SectionCard } from '../../components/SectionCard'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PayForm } from './PayForm'
import { money, type PayView } from './jobValues'

type Entry = NonNullable<PayView['current']>

/** The agreed pay. HR may set it without being able to read it back; only those allowed to see salaries read it. */
export function PayCard({ employeeId, hasJob }: { employeeId: string; hasJob: boolean }) {
  const { t, i18n } = useTranslation()
  const settings = useCompanySettings()
  const [open, setOpen] = useState(false)
  const pay = useQuery({
    queryKey: ['employees', employeeId, 'pay'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/pay', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  if (pay.isError) return null // a person who may not see pay (or the job) simply sees no pay card
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const show = (entry: Entry) =>
    pay.data?.masked || entry.annualCtc == null ? '••••' : money(entry.annualCtc, entry.currency, i18n.language)
  const current = pay.data?.current
  const upcoming = pay.data?.upcoming
  return (
    <SectionCard
      icon={Banknote}
      title={t('employees.pay.title')}
      about={t(pay.data?.masked ? 'employees.pay.hidden' : 'employees.pay.about')}
      action={
        pay.data?.canSet &&
        hasJob && (
          <Button variant="outline" onClick={() => setOpen(true)}>
            <Pencil aria-hidden />
            {t(current || upcoming ? 'employees.pay.change' : 'employees.pay.set')}
          </Button>
        )
      }
    >
      {pay.isSuccess && !current && !upcoming && <p className="text-sm text-muted-foreground">{t('employees.pay.none')}</p>}
      {current && (
        <div>
          <p className="text-sm text-muted-foreground">{t('employees.pay.annual')}</p>
          <p className="text-2xl leading-tight font-bold tracking-tight" aria-label={pay.data?.masked ? t('employees.pay.masked') : undefined}>
            {show(current)}
          </p>
          <p className="mt-1 text-sm text-muted-foreground">
            {[
              current.monthly != null && !pay.data?.masked && t('employees.pay.monthly', { amount: money(current.monthly, current.currency, i18n.language) }),
              t('employees.pay.since', { date: formatDate(current.validFrom, dateFormat) }),
            ]
              .filter(Boolean)
              .join(' · ')}
          </p>
        </div>
      )}
      {upcoming && (
        <div className={current ? 'border-t pt-4' : ''}>
          <p className="text-sm text-muted-foreground">
            {t('employees.pay.upcoming')} · {t('employees.pay.since', { date: formatDate(upcoming.validFrom, dateFormat) })}
          </p>
          <p className="text-lg font-semibold">{show(upcoming)}</p>
        </div>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('employees.pay.title')}</SheetTitle>
          </SheetHeader>
          {open && <PayForm employeeId={employeeId} close={() => setOpen(false)} />}
        </SheetContent>
      </Sheet>
    </SectionCard>
  )
}
