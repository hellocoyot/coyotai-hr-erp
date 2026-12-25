import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field } from '../../components/Form'

type Account = components['schemas']['BankAccountView']
type Values = { holderName: string; bankName: string; accountNumber: string; ifsc: string }

const IFSC = /^[A-Za-z]{4}0[A-Za-z0-9]{6}$/

/** Bank accounts for salary. Several per person; one takes the salary. Switched off, never deleted. */
export function BankAccounts({ employeeId, canEdit, holderName }: { employeeId: string; canEdit: boolean; holderName: string }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const key = ['employees', employeeId, 'bank-accounts']
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<{ account: Account | null; opened: number }>({ account: null, opened: 0 })
  const accounts = useQuery({
    queryKey: key,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees/{id}/bank-accounts', { params: { path: { id: employeeId } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: key })
  const act = useMutation({
    mutationFn: async (run: () => Promise<{ error?: unknown; response: Response }>) => {
      const { error, response } = await run()
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.bank.done')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const show = (account: Account | null) => {
    setEditing((previous) => ({ account, opened: previous.opened + 1 }))
    setOpen(true)
  }
  const masked = accounts.data?.some((a) => a.masked)

  return (
    <Card className="gap-4 p-5">
      <div className="-mx-5 -mt-5 flex flex-wrap items-center justify-between gap-2 border-b px-5 py-4">
        <div>
          <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('employees.bank.title')}</h2>
          <p className="text-sm text-muted-foreground">{t(masked ? 'employees.bank.maskedAbout' : 'employees.bank.about')}</p>
        </div>
        {canEdit && (
          <PlainButton variant="outline" size="sm" onClick={() => show(null)}>
            <Plus />
            {t('employees.bank.add')}
          </PlainButton>
        )}
      </div>
      {accounts.isError && <p role="alert">{t('error.unknown')}</p>}
      {accounts.isSuccess && accounts.data.length === 0 && <p className="text-sm text-muted-foreground">{t('employees.bank.none')}</p>}
      <ul className="-my-3 divide-y empty:hidden">
        {accounts.data?.map((a) => (
          <li key={a.id} className={`flex flex-wrap items-center justify-between gap-2 py-3 ${a.active ? '' : 'text-muted-foreground'}`}>
            <div className="min-w-0">
              <p className="font-medium">
                {a.bankName}
                {a.salaryAccount && <Badge className="ms-2 align-middle">{t('employees.bank.salary')}</Badge>}
                {!a.active && (
                  <Badge variant="outline" className="ms-2 align-middle">
                    {t('setup.off')}
                  </Badge>
                )}
              </p>
              <p className="font-mono text-sm">{a.accountNumber}</p>
              <p className="text-sm text-muted-foreground">{[a.holderName, a.ifsc].filter(Boolean).join(' · ')}</p>
            </div>
            {canEdit && (
              <div className="flex flex-wrap gap-1">
                {a.active && (
                  <PlainButton variant="ghost" size="sm" onClick={() => show(a)}>
                    {t('setup.edit')}
                  </PlainButton>
                )}
                {a.active && !a.salaryAccount && (
                  <PlainButton
                    variant="ghost"
                    size="sm"
                    disabled={act.isPending}
                    onClick={() =>
                      act.mutate(() => api.POST('/api/v1/employees/{id}/bank-accounts/{accountId}/salary', { params: { path: { id: employeeId, accountId: a.id } } }))
                    }
                  >
                    {t('employees.bank.makeSalary')}
                  </PlainButton>
                )}
                <PlainButton
                  variant="ghost"
                  size="sm"
                  disabled={act.isPending}
                  onClick={() =>
                    act.mutate(() =>
                      api.PUT('/api/v1/employees/{id}/bank-accounts/{accountId}/active', {
                        params: { path: { id: employeeId, accountId: a.id } },
                        body: { active: !a.active },
                      }),
                    )
                  }
                >
                  {t(a.active ? 'setup.switchOff' : 'setup.switchOn')}
                </PlainButton>
              </div>
            )}
          </li>
        ))}
      </ul>

      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t(editing.account ? 'employees.bank.change' : 'employees.bank.add')}</SheetTitle>
          </SheetHeader>
          <BankForm key={editing.opened} employeeId={employeeId} account={editing.account} holderName={holderName} close={() => setOpen(false)} done={refresh} />
        </SheetContent>
      </Sheet>
    </Card>
  )
}

function BankForm({ employeeId, account, holderName, close, done }: { employeeId: string; account: Account | null; holderName: string; close: () => void; done: () => void }) {
  const { t } = useTranslation()
  const form = useForm<Values>({
    defaultValues: { holderName: account?.holderName ?? holderName, bankName: account?.bankName ?? '', accountNumber: '', ifsc: account?.ifsc ?? '' },
  })
  const { register, formState } = form
  const required = formState.errors
  const save = useMutation({
    mutationFn: async (values: Values) => {
      const body = {
        holderName: values.holderName.trim(),
        bankName: values.bankName.trim(),
        accountNumber: values.accountNumber.trim(),
        ifsc: values.ifsc.trim() || undefined,
        version: account?.version,
      }
      const { error, response } = account
        ? await api.PUT('/api/v1/employees/{id}/bank-accounts/{accountId}', { params: { path: { id: employeeId, accountId: account.id } }, body })
        : await api.POST('/api/v1/employees/{id}/bank-accounts', { params: { path: { id: employeeId } }, body })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => {
      toast.success(t('employees.bank.saved'))
      done()
      close()
    },
  })
  return (
    <form noValidate className="flex flex-col gap-4 px-5 pb-6" onSubmit={form.handleSubmit((values) => save.mutate(values))}>
      <Field label={`${t('employees.bank.holder')} *`} error={required.holderName ? t('fields.required') : undefined} {...register('holderName', { required: true })} />
      <Field label={`${t('employees.bank.bankName')} *`} error={required.bankName ? t('fields.required') : undefined} {...register('bankName', { required: true })} />
      <Field
        label={account ? t('employees.bank.accountKeep') : `${t('employees.bank.account')} *`}
        inputMode="text"
        autoComplete="off"
        error={required.accountNumber ? t('fields.required') : undefined}
        {...register('accountNumber', { required: !account })}
      />
      <Field
        label={t('employees.bank.ifsc')}
        placeholder="SBIN0001234"
        error={required.ifsc ? t('employees.bank.ifscCheck') : undefined}
        {...register('ifsc', { validate: (v) => v.trim() === '' || IFSC.test(v.trim()) })}
      />
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${save.error.message}`, t('error.check'))}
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
