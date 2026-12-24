import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { z } from 'zod'
import { api } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { Page } from '../../components/Page'

const schema = z.object({ email: z.email('fields.email_invalid') })
type Values = z.infer<typeof schema>

export function ForgotPasswordPage({ product }: { product: string }) {
  const { t } = useTranslation()
  const { register, handleSubmit, formState } = useForm<Values>({ resolver: zodResolver(schema) })
  const send = useMutation({
    mutationFn: async (body: Values) => {
      const { response } = await api.POST('/api/v1/auth/password/forgot', { body })
      if (!response.ok) throw new Error('unknown')
    },
  })

  return (
    <Page product={product} title={t('forgot.title')}>
      {send.isSuccess ? (
        <p role="status" className="rounded-lg bg-success-soft px-4 py-3.5 sm:px-5 text-sm text-success">
          {t('forgot.sent')}
        </p>
      ) : (
        <form noValidate className="flex flex-col gap-4" onSubmit={handleSubmit((values) => send.mutate(values))}>
          <Field
            label={t('fields.email')}
            type="email"
            autoComplete="username"
            error={formState.errors.email && t('fields.email_invalid')}
            {...register('email')}
          />
          {send.isError && (
            <p role="alert" className="text-sm text-destructive">
              {t('error.unknown')}
            </p>
          )}
          <Button busy={send.isPending}>{t('forgot.submit')}</Button>
        </form>
      )}
      <Link to="/" className="w-fit text-sm font-semibold text-primary underline-offset-4 hover:underline">
        {t('forgot.back')}
      </Link>
    </Page>
  )
}
