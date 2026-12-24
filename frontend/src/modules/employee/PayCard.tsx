import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api } from '../../api/client'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PayForm } from './PayForm'
import type { PayView } from './jobValues'

type Entry = NonNullable<PayView['current']>

function money(amount: string, currency: string, language: string): string {
  try {
    return new Intl.NumberFormat(language, { style: 'currency', currency }).format(Number(amount))
  } catch {
    return `${currency} ${amount}`
  }
}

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
    <Card className="gap-4 p-5">
      <div className="-mx-5 -mt-5 flex flex-wrap items-center justify-between gap-2 border-b px-5 py-4">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('employees.pay.title')}</h2>
          <p className="text-sm text-muted-foreground">{t(pay.data?.masked ? 'employees.pay.hidden' : 'employees.pay.about')}</p>
        </div>
        {pay.data?.canSet && hasJob && (
          <Button variant="outline" size="sm" onClick={() => setOpen(true)}>
            {t(current || upcoming ? 'employees.pay.change' : 'employees.pay.set')}
          </Button>
        )}
      </div>
      {pay.isSuccess && !current && !upcoming && <p className="text-sm text-muted-foreground">{t('employees.pay.none')}</p>}
      {current && (
        <div>
          <p className="text-sm text-muted-foreground">{t('employees.pay.annual')}</p>
          <p className="text-lg font-semibold" aria-label={pay.data?.masked ? t('employees.pay.masked') : undefined}>
            {show(current)}
          </p>
          {current.monthly != null && !pay.data?.masked && (
            <p className="text-sm text-muted-foreground">{t('employees.pay.monthly', { amount: money(current.monthly, current.currency, i18n.language) })}</p>
          )}
          <p className="text-sm text-muted-foreground">{t('employees.pay.since', { date: formatDate(current.validFrom, dateFormat) })}</p>
        </div>
      )}
      {upcoming && (
        <div>
          <p className="text-sm text-muted-foreground">
            {t('employees.pay.upcoming')} · {t('employees.pay.since', { date: formatDate(upcoming.validFrom, dateFormat) })}
          </p>
          <p className="font-medium">{show(upcoming)}</p>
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
    </Card>
  )
}
