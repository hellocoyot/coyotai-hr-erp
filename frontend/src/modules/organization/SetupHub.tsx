import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { useCompanies } from '../tenancy/useCompanies'
import { setupGroupsFor } from './setupSections'
import { PageHeader } from '../../components/PageHeader'

/** The Setup front page: every setup screen the person may open, under a few headings. */
export function SetupHub() {
  const { t } = useTranslation()
  const company = useCompanies().data
  return (
    <div className="flex flex-col gap-8">
      <PageHeader title={t('setup.title')} />
      {setupGroupsFor(company?.permissions ?? [], company?.modules ?? []).map((group) => (
        <section key={group.key} aria-labelledby={`setup-group-${group.key}`} className="flex flex-col gap-3">
          <h2 id={`setup-group-${group.key}`} className="text-lg font-semibold">
            {t(`setup.groups.${group.key}`)}
          </h2>
          <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            {group.sections.map((s) => (
              <li key={s.key}>
                <Card className="h-full p-0 transition-colors hover:border-primary/40 hover:bg-accent/40">
                  <Link to={`/setup/${s.key}`} aria-label={t(`setup.tabs.${s.key}`)} aria-describedby={`setup-hint-${s.key}`} className="flex h-full items-start gap-3 p-4">
                    <span className="grid size-10 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
                      <s.icon aria-hidden className="size-5" />
                    </span>
                    <span className="flex min-w-0 flex-col gap-0.5">
                      <span className="font-semibold">{t(`setup.tabs.${s.key}`)}</span>
                      <span id={`setup-hint-${s.key}`} className="text-sm text-muted-foreground">{t(`setup.hint.${s.key}`)}</span>
                    </span>
                  </Link>
                </Card>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  )
}
