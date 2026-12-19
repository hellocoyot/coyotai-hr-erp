import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Card } from '@/components/ui/card'
import { useCompanies } from '../tenancy/useCompanies'
import { setupGroups } from './setupSections'

/** The Setup front page: every setup screen the person may open, under a few headings. */
export function SetupHub() {
  const { t } = useTranslation()
  const permissions = useCompanies().data?.permissions ?? []
  return (
    <div className="flex flex-col gap-6">
      <h1 className="text-2xl font-semibold">{t('setup.title')}</h1>
      {setupGroups.map((group) => {
        const sections = group.sections.filter((s) => permissions.includes(s.permission))
        if (sections.length === 0) return null
        return (
          <section key={group.key} aria-labelledby={`setup-group-${group.key}`} className="flex flex-col gap-2">
            <h2 id={`setup-group-${group.key}`} className="text-sm font-semibold tracking-wide text-muted-foreground uppercase">
              {t(`setup.groups.${group.key}`)}
            </h2>
            <ul className="grid gap-3 sm:grid-cols-2">
              {sections.map((s) => (
                <li key={s.key}>
                  <Card className="h-full p-0 transition-colors hover:bg-secondary">
                    <Link to={`/setup/${s.key}`} aria-label={t(`setup.tabs.${s.key}`)} aria-describedby={`setup-hint-${s.key}`} className="flex h-full items-start gap-3 p-4">
                      <s.icon aria-hidden className="mt-0.5 size-5 shrink-0 text-primary" />
                      <span className="flex min-w-0 flex-col gap-0.5">
                        <span className="font-medium">{t(`setup.tabs.${s.key}`)}</span>
                        <span id={`setup-hint-${s.key}`} className="text-sm text-muted-foreground">{t(`setup.hint.${s.key}`)}</span>
                      </span>
                    </Link>
                  </Card>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
    </div>
  )
}
