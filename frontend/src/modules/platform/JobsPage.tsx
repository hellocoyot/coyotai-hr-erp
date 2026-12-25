import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock, LoaderCircle, Play, Timer } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { ListCard, ListRow } from '../../components/ListCard'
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

const LOOKS: Record<string, 'success' | 'destructive' | 'outline'> = { OK: 'success', FAILED: 'destructive' }

/** Platform → Scheduled jobs: what the system does by itself, when, and how the last run went. */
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
      {jobs.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {jobs.isError && <p role="alert">{t('error.unknown')}</p>}
      {jobs.isSuccess && jobs.data.length === 0 && <EmptyState icon={Timer}>{t('setup.empty')}</EmptyState>}
      {jobs.isSuccess && jobs.data.length > 0 && (
        <ListCard label={t('platform.jobs.title')}>
          {jobs.data.map((job) => (
            <ListRow
              key={job.name}
              icon={Timer}
              // A job without a plain name yet is shown by its code name.
              title={t(`platform.jobs.names.${job.name.replace('.', '_')}`, job.name)}
              badges={job.lastRun && <Badge variant={LOOKS[job.lastRun.status] ?? 'outline'}>{t(`platform.jobs.status.${job.lastRun.status}`)}</Badge>}
              actions={
                admin && (
                  <Button variant="outline" size="sm" disabled={run.isPending} onClick={() => run.mutate(job.name)}>
                    {run.isPending && run.variables === job.name ? <LoaderCircle aria-hidden className="animate-spin" /> : <Play aria-hidden />}
                    {t('platform.jobs.runNow')}
                  </Button>
                )
              }
            >
              <p className="mt-0.5 text-pretty text-muted-foreground">{job.description}</p>
              <p className="mt-2 flex flex-wrap items-center gap-x-5 gap-y-1">
                <span className="flex items-center gap-1.5">
                  <Clock aria-hidden className="size-4 shrink-0 text-muted-foreground" />
                  {schedule(
                    job.cron,
                    (time) => t('platform.jobs.daily', { time }),
                    (minute) => t('platform.jobs.hourly', { minute }),
                    (minutes) => t('platform.jobs.often', { minutes }),
                  )}
                </span>
                <span className="text-muted-foreground">
                  {job.lastRun
                    ? [t('platform.jobs.lastRun', { time: when.format(new Date(job.lastRun.startedAt)) }), job.lastRun.message].filter(Boolean).join(' · ')
                    : t('platform.jobs.never')}
                </span>
              </p>
            </ListRow>
          ))}
        </ListCard>
      )}
    </>
  )
}
