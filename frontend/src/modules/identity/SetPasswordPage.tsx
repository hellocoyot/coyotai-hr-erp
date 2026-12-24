import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation, useNavigate } from 'react-router'
import { api, errorCode } from '../../api/client'
import { Button, Field } from '../../components/Form'
import { Page } from '../../components/Page'

/** Used for both invitations and resets. The one-time secret is after "#" in the link. */
export function SetPasswordPage({ product }: { product: string }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const token = new URLSearchParams(useLocation().hash.slice(1)).get('token') ?? ''
  const [password, setPassword] = useState('')
  const [visible, setVisible] = useState(false)
  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/auth/password/set', { body: { token, password } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: async () => {
      await queryClient.resetQueries({ queryKey: ['me'] })
      void navigate('/', { replace: true, state: { passwordSaved: true } })
    },
  })

  return (
    <Page product={product} title={t('setPassword.title')}>
      <form
        noValidate
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault()
          save.mutate()
        }}
      >
        <p className="text-sm text-muted-foreground">{t('setPassword.hint')}</p>
        <Field
          label={t('fields.newPassword')}
          type={visible ? 'text' : 'password'}
          autoComplete="new-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={visible} onChange={(event) => setVisible(event.target.checked)} />
          {t('fields.showPassword')}
        </label>
        {save.isError && (
          <p role="alert" className="text-sm text-destructive">
            {t(`error.${save.error.message}`, t('error.unknown'))}
          </p>
        )}
        <Button busy={save.isPending}>{t('setPassword.submit')}</Button>
      </form>
      <Link to="/forgot-password" className="w-fit text-sm font-semibold text-primary underline-offset-4 hover:underline">
        {t('signIn.forgot')}
      </Link>
    </Page>
  )
}
