import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as IconButton } from '@/components/ui/button'
import { api } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { type LeavePolicy, Refused, refusedText } from './leaveValues'

/** The order a legal company's policies are tried in: the first that fits a person is used. */
export function LeavePolicyOrder({ legalEntityId, policies, close }: { legalEntityId: string; policies: LeavePolicy[]; close: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [order, setOrder] = useState(policies)
  const [validFrom, setValidFrom] = useState('')
  const move = (from: number, to: number) => {
    const next = [...order]
    next.splice(to, 0, ...next.splice(from, 1))
    setOrder(next)
  }
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/leave-policies/order', { body: { legalEntityId, policyIds: order.map((p) => p.id), validFrom: validFrom || undefined } })
      if (!response.ok) throw new Refused(error)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['leave'] })
      toast.success(t('setup.saved'))
      close()
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-5 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <p className="text-sm text-muted-foreground">{t('leave.policy.orderAbout')}</p>
      <ol className="flex flex-col gap-2">
        {order.map((p, i) => (
          <li key={p.id} className="flex items-center justify-between gap-2 rounded-lg border px-3 py-2 text-sm">
            <span className="min-w-0 break-words">
              {i + 1}. {p.name}
            </span>
            <span className="flex gap-1">
              <IconButton type="button" size="icon" variant="ghost" aria-label={t('leave.policy.up', { name: p.name })} disabled={i === 0} onClick={() => move(i, i - 1)}>
                <ArrowUp aria-hidden />
              </IconButton>
              <IconButton type="button" size="icon" variant="ghost" aria-label={t('leave.policy.down', { name: p.name })} disabled={i === order.length - 1} onClick={() => move(i, i + 1)}>
                <ArrowDown aria-hidden />
              </IconButton>
            </span>
          </li>
        ))}
      </ol>
      <div className="flex flex-col gap-1">
        <Field label={t('time.countsFrom')} type="date" value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
        <p className="text-sm text-muted-foreground">{t('leave.policy.changeHint')}</p>
      </div>
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {refusedText(t, save.error)}
        </p>
      )}
      <Button busy={save.isPending}>{t('setup.save')}</Button>
    </form>
  )
}
