import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { today } from './employeeValues'
import { parseAmount } from './jobValues'

/** Agree a new annual cost to company from a day. The currency is the legal entity's, so it is not asked. */
export function PayForm({ employeeId, close }: { employeeId: string; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [amount, setAmount] = useState('')
  const [from, setFrom] = useState(today())
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState<string>()
  const save = useMutation({
    mutationFn: async () => {
      const value = parseAmount(amount)
      if (value === undefined) throw new Error('pay.amount')
      if (!/^\d{4}-\d{2}-\d{2}$/.test(from)) throw new Error('pay.date')
      const { error, response } = await api.POST('/api/v1/employees/{id}/pay', {
        params: { path: { id: employeeId } },
        body: { annualCtc: value, effectiveFrom: from, reason: reason.trim() || undefined },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'pay'] })
      toast.success(t('employees.pay.saved'))
      close()
    },
    onError: (error) => setProblem(error.message),
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        setProblem(undefined)
        save.mutate()
      }}
    >
      <Field label={`${t('employees.pay.annual')} *`} inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
      <Field label={`${t('employees.job.effectiveFrom')} *`} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
      <p className="-mt-3 text-sm text-muted-foreground">{t('employees.pay.hint')}</p>
      <Field label={t('employees.history.reason')} maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
      <p className="-mt-3 text-sm text-muted-foreground">{t('employees.history.reasonHint')}</p>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${problem}`, t('error.check'))}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <Button busy={save.isPending}>{t('setup.save')}</Button>
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
      </div>
    </form>
  )
}
