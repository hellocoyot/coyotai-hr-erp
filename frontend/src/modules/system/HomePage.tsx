import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'
import { Page } from '../../components/Page'
import { SetupLink } from '../organization/SetupLink'
import { CompanySwitcher } from '../tenancy/CompanySwitcher'

export function HomePage({ product, name, email }: { product: string; name: string; email: string }) {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const signIns = useQuery({
    queryKey: ['sign-ins'],
    queryFn: async () => (await api.GET('/api/v1/auth/me/sign-ins')).data ?? [],
  })
  const signOut = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST('/api/v1/auth/logout')
      if (!response.ok) throw new Error('sign out failed')
    },
    onSuccess: async () => {
      queryClient.removeQueries({ predicate: (query) => !['me', 'system-info'].includes(String(query.queryKey[0])) })
      await queryClient.resetQueries({ queryKey: ['me'] })
    },
  })
  const when = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' })

  return (
    <Page product={product} title={t('home.welcome', { name })}>
      <p className="text-center break-all text-gray-600">{email}</p>
      <CompanySwitcher />
      <SetupLink />
      <h2 className="font-semibold">{t('home.recent')}</h2>
      <ul className="divide-y divide-gray-200 text-sm">
        {signIns.data?.map((entry) => (
          <li key={entry.at} className="flex justify-between gap-3 py-2">
            <span>{t(`home.outcome.${entry.outcome}`)}</span>
            <time dateTime={entry.at} className="text-gray-600">
              {when.format(new Date(entry.at))}
            </time>
          </li>
        ))}
      </ul>
      {signOut.isError && (
        <p role="alert" className="text-sm text-red-700">
          {t('error.unknown')}
        </p>
      )}
      <button
        type="button"
        onClick={() => signOut.mutate()}
        className="rounded-md border border-gray-300 px-4 py-2 font-medium"
      >
        {t('home.signOut')}
      </button>
    </Page>
  )
}
