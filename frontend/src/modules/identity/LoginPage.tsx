import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router'
import { z } from 'zod'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { Page } from '../../components/Page'

const schema = z.object({
  email: z.string().trim().min(1, 'fields.required'),
  password: z.string().min(1, 'fields.required'),
})
type Values = z.infer<typeof schema>

export function LoginPage({ product }: { product: string }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const passwordSaved = Boolean((useLocation().state as { passwordSaved?: boolean } | null)?.passwordSaved)
  const { register, handleSubmit, formState } = useForm<Values>({ resolver: zodResolver(schema) })
  const login = useMutation({
    mutationFn: async (body: Values) => {
      const { data, error } = await api.POST('/api/v1/auth/login', { body })
      if (!data) throw new Error(errorCode(error))
      return data
    },
    onSuccess: (me) => queryClient.setQueryData(['me'], me),
  })
  const fieldError = (key?: string) => (key ? t(key) : undefined)

  return (
    <Page product={product} title={t('signIn.title')}>
      {passwordSaved && <p role="status" className="rounded-lg bg-success-soft px-4 py-3.5 sm:px-5 text-sm text-success">{t('signIn.passwordSaved')}</p>}
      <form noValidate className="flex flex-col gap-4" onSubmit={handleSubmit((values) => login.mutate(values))}>
        <Field
          label={t('fields.email')}
          type="email"
          autoComplete="username"
          error={fieldError(formState.errors.email?.message)}
          {...register('email')}
        />
        <Field
          label={t('fields.password')}
          type="password"
          autoComplete="current-password"
          error={fieldError(formState.errors.password?.message)}
          {...register('password')}
        />
        {login.isError && (
          <p role="alert" className="text-sm text-destructive">
            {t(`error.${login.error.message}`, t('error.unknown'))}
          </p>
        )}
        <Button busy={login.isPending}>{t('signIn.submit')}</Button>
      </form>
      <Link to="/forgot-password" className="w-fit text-sm font-semibold text-primary underline-offset-4 hover:underline">
        {t('signIn.forgot')}
      </Link>
    </Page>
  )
}
