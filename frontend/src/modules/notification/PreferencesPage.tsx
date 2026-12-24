import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'

/** Each person chooses, for every kind of message, whether it comes by email and in the app. */
export function PreferencesPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const prefs = useQuery({
    queryKey: ['notifications', 'preferences'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/notifications/preferences')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const save = useMutation({
    mutationFn: async (change: { type: string; email: boolean; inApp: boolean }) => {
      const { response } = await api.PUT('/api/v1/notifications/preferences/{type}', {
        params: { path: { type: change.type } },
        body: { email: change.email, inApp: change.inApp },
      })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications', 'preferences'] }),
    onError: () => toast.error(t('error.unknown')),
  })

  return (
    <>
      <PageHeader title={t('notifications.settingsTitle')} description={t('notifications.settingsAbout')} />
      {prefs.isPending && <Skeleton className="h-24 w-full" />}
      {prefs.isError && <p role="alert">{t('error.unknown')}</p>}
      {prefs.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="divide-y">
            {prefs.data.map((pref) => (
              <li key={pref.type} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 sm:px-5 text-sm">
                <span className="font-medium">{pref.label}</span>
                <span className="flex gap-4">
                  <label className="flex items-center gap-2">
                    <input
                      type="checkbox"
                      checked={pref.email}
                      disabled={save.isPending}
                      onChange={(e) => save.mutate({ type: pref.type, email: e.target.checked, inApp: pref.inApp })}
                    />
                    {t('notifications.byEmail')}
                  </label>
                  <label className="flex items-center gap-2">
                    <input
                      type="checkbox"
                      checked={pref.inApp}
                      disabled={save.isPending}
                      onChange={(e) => save.mutate({ type: pref.type, email: pref.email, inApp: e.target.checked })}
                    />
                    {t('notifications.inApp')}
                  </label>
                </span>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  )
}
