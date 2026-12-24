import { Mail, Phone, UsersRound } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { PageHeader } from '../../components/PageHeader'
import { Avatar } from './Avatar'
import { useTeam } from './useTeam'
import { EmptyState } from '../../components/EmptyState'

const contact = 'flex items-center gap-3 px-5 py-3 transition-colors hover:bg-accent/50'

/** My team: the people who report to the signed-in person, with only name, photo, job title, email and phone. */
export function TeamPage() {
  const { t } = useTranslation()
  const team = useTeam()
  return (
    <>
      <PageHeader title={t('employees.team.title')} description={t('employees.team.subtitle')} />
      {team.isPending && (
        <div role="status" aria-label={t('app.loading')} className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-52 w-full" />
          ))}
        </div>
      )}
      {team.isError && <p role="alert">{t('error.unknown')}</p>}
      {team.isSuccess && team.data.length === 0 && <EmptyState icon={UsersRound}>{t('employees.team.empty')}</EmptyState>}
      {team.isSuccess && team.data.length > 0 && (
        <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {team.data.map((m) => (
            <li key={m.id}>
              <Card className="h-full gap-0 overflow-hidden py-0">
                <div className="flex items-center gap-4 p-5">
                  <Avatar id={m.id} name={m.name} photoFileId={m.photoFileId} size="lg" />
                  <div className="min-w-0">
                    <h2 className="text-lg leading-snug font-semibold break-words">{m.name}</h2>
                    {m.designation && <p className="text-sm break-words text-muted-foreground">{m.designation}</p>}
                  </div>
                </div>
                {(m.workEmail || m.contactNumber) && (
                  <div className="mt-auto divide-y border-t text-sm">
                    {m.workEmail && (
                      <a className={contact} href={`mailto:${m.workEmail}`}>
                        <Mail aria-hidden className="size-4 shrink-0 text-primary" />
                        <span className="min-w-0 break-words">{m.workEmail}</span>
                      </a>
                    )}
                    {m.contactNumber && (
                      <a className={contact} href={`tel:${m.contactNumber}`}>
                        <Phone aria-hidden className="size-4 shrink-0 text-primary" />
                        {m.contactNumber}
                      </a>
                    )}
                  </div>
                )}
              </Card>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}
