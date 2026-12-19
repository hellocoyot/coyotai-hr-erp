import { Mail, Phone } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { PageHeader } from '../../components/PageHeader'
import { Avatar } from './Avatar'
import { useTeam } from './useTeam'

/** My team: the people who report to the signed-in person, with only name, photo, job title, email and phone. */
export function TeamPage() {
  const { t } = useTranslation()
  const team = useTeam()
  return (
    <>
      <PageHeader title={t('employees.team.title')} description={t('employees.team.subtitle')} />
      {team.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-16 w-full" />
          ))}
        </div>
      )}
      {team.isError && <p role="alert">{t('error.unknown')}</p>}
      {team.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {team.data.length === 0 && <p className="p-8 text-center text-muted-foreground">{t('employees.team.empty')}</p>}
          <ul className="divide-y">
            {team.data.map((m) => (
              <li key={m.id} className="flex items-center gap-3 px-4 py-3">
                <Avatar id={m.id} name={m.name} photoFileId={m.photoFileId} />
                <div className="min-w-0 flex-1">
                  <p className="truncate font-medium">{m.name}</p>
                  {m.designation && <p className="truncate text-sm text-muted-foreground">{m.designation}</p>}
                  <p className="flex flex-wrap gap-x-4 text-sm text-muted-foreground">
                    {m.workEmail && (
                      <a className="inline-flex items-center gap-1 break-all hover:underline" href={`mailto:${m.workEmail}`}>
                        <Mail className="size-3.5" />
                        {m.workEmail}
                      </a>
                    )}
                    {m.contactNumber && (
                      <a className="inline-flex items-center gap-1 hover:underline" href={`tel:${m.contactNumber}`}>
                        <Phone className="size-3.5" />
                        {m.contactNumber}
                      </a>
                    )}
                  </p>
                </div>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  )
}
