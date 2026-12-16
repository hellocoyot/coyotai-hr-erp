import { useQuery } from '@tanstack/react-query'
import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '../../api/client'

export function HomePage() {
  const { t } = useTranslation()
  const { data, isPending, isError } = useQuery({
    queryKey: ['system-info'],
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/system/info')
      if (error || !data) throw new Error('system info unavailable')
      return data
    },
  })

  useEffect(() => {
    if (data) document.title = data.name
  }, [data])

  return (
    <main className="mx-auto flex min-h-svh max-w-md flex-col items-center justify-center gap-3 p-6 text-center">
      {isPending && <p>{t('home.loading')}</p>}
      {isError && <p role="alert">{t('home.error')}</p>}
      {data && (
        <>
          <h1 className="text-3xl font-semibold">{data.name}</h1>
          <p className="text-gray-600">{t('home.connected', { version: data.version })}</p>
        </>
      )}
    </main>
  )
}
