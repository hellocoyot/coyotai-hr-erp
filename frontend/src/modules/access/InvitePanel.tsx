import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button, Field } from '../../components/Form'
import { useInvite } from './useInvite'

export function InviteForm({ done }: { done: () => void }) {
  const { t } = useTranslation()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const invite = useInvite(done)
  return (
    <form
      noValidate
      className="flex flex-col gap-4 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        invite.mutate({ email, fullName })
      }}
    >
      <Field label={t('access.fullName')} value={fullName} onChange={(e) => setFullName(e.target.value)} />
      <Field label={t('fields.email')} type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
      {invite.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(invite.error.message === 'member.exists' ? 'error.member.exists' : 'error.check')}
        </p>
      )}
      <Button busy={invite.isPending}>{t('access.send')}</Button>
    </form>
  )
}
