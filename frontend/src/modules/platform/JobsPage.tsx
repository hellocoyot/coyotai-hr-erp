import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Play } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useMe } from '../identity/useMe'

/**
 * "0 10 2 * * *" becomes "Every day at 02:10 (UTC)" and "0 20 * * * *" becomes "Every hour at 20 minutes past";
 * a run every few minutes becomes "Every 15 minutes"; anything else is shown as it is.
 */
function schedule(cron: string, daily: (time: string) => string, hourly: (minute: string) => string, often: (minutes: string) => string) {
  const day = /^0 (\d+) (\d+) \* \* \*$/.exec(cron)
  if (day) return daily(`${day[2].padStart(2, '0')}:${day[1].padStart(2, '0')}`)
  const hour = /^0 (\d+) \* \* \* \*$/.exec(cron)
  if (hour) return hourly(hour[1])
  const every = /^0 \*\/(\d+) \* \* \* \*$/.exec(cron)
  return every ? often(every[1]) : cron
}

export function JobsPage() {
  const { t, i18n } = useTranslation()
  const queryClient = useQueryClient()
  const admin = useMe().data?.platformAdmin === true
  const jobs = useQuery({
    queryKey: ['platform', 'jobs'],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/jobs')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const run = useMutation({
    mutationFn: async (name: string) => {
      const { data, response } = await api.POST('/api/platform/v1/jobs/{name}/run', { params: { path: { name } } })
      if (!response.ok || !data) throw new Error('unknown')
      return data
    },
    onSuccess: async (result) => {
      toast[result.status === 'OK' ? 'success' : 'error'](t(`platform.jobs.result.${result.status}`))
      await queryClient.invalidateQueries({ queryKey: ['platform', 'jobs'] })
    },
    onError: () => toast.error(t('error.unknown')),
  })
  const when = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' })

  return (
    <>
      <PageHeader title={t('platform.jobs.title')} description={t('platform.jobs.about')} />
      {jobs.isPending && <Skeleton className="h-32 w-full" />}
      {jobs.isError && <p role="alert">{t('error.unknown')}</p>}
      {jobs.isSuccess && jobs.data.length === 0 && <p className="text-muted-foreground">{t('setup.empty')}</p>}
      <div className="flex flex-col gap-3">
        {jobs.data?.map((job) => (
          <Card key={job.name} className="gap-2 p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 className="text-[1.0625rem] leading-snug font-semibold">{job.name}</h2>
                <p className="text-sm text-muted-foreground">{job.description}</p>
                <p className="text-xs text-muted-foreground">
                  {schedule(
                    job.cron,
                    (time) => t('platform.jobs.daily', { time }),
                    (minute) => t('platform.jobs.hourly', { minute }),
                    (minutes) => t('platform.jobs.often', { minutes }),
                  )}
                </p>
              </div>
              {admin && (
                <Button variant="outline" size="sm" disabled={run.isPending} onClick={() => run.mutate(job.name)}>
                  <Play />
                  {t('platform.jobs.runNow')}
                </Button>
              )}
            </div>
            {job.lastRun ? (
              <div className="flex flex-wrap items-center gap-2 text-sm">
                <Badge variant={job.lastRun.status === 'FAILED' ? 'destructive' : 'success'}>
                  {t(`platform.jobs.status.${job.lastRun.status}`)}
                </Badge>
                <span className="text-muted-foreground">{when.format(new Date(job.lastRun.startedAt))}</span>
                {job.lastRun.message && <span>{job.lastRun.message}</span>}
              </div>
            ) : (
              <p className="text-sm text-muted-foreground">{t('platform.jobs.never')}</p>
            )}
          </Card>
        ))}
      </div>
    </>
  )
}
