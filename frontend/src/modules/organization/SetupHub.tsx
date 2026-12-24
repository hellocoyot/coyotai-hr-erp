import { ChevronRight } from 'lucide-react'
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
    <>
      <PageHeader title={t('setup.title')} />
      {/* On a wide screen the sections run down two columns, in the same order. */}
      <div className="gap-6 xl:columns-2">
        {setupGroupsFor(company?.permissions ?? [], company?.modules ?? []).map((group) => (
          <section key={group.key} aria-labelledby={`setup-group-${group.key}`} className="mb-6 break-inside-avoid">
            <Card className="gap-0 overflow-hidden py-0">
              <h2 id={`setup-group-${group.key}`} className="border-b px-5 py-4 text-[1.0625rem] leading-snug font-semibold">
                {t(`setup.groups.${group.key}`)}
              </h2>
              <ul className="divide-y">
                {group.sections.map((s) => (
                  <li key={s.key}>
                    <Link
                      to={`/setup/${s.key}`}
                      aria-label={t(`setup.tabs.${s.key}`)}
                      aria-describedby={`setup-hint-${s.key}`}
                      className="flex items-center gap-3.5 px-5 py-3 text-sm outline-none transition-colors hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset"
                    >
                      <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-accent text-accent-foreground">
                        <s.icon aria-hidden className="size-[1.125rem]" />
                      </span>
                      <span className="flex min-w-0 flex-1 flex-col">
                        <span className="font-semibold">{t(`setup.tabs.${s.key}`)}</span>
                        <span id={`setup-hint-${s.key}`} className="text-muted-foreground">
                          {t(`setup.hint.${s.key}`)}
                        </span>
                      </span>
                      <ChevronRight aria-hidden className="size-4 shrink-0 text-muted-foreground rtl:rotate-180" />
                    </Link>
                  </li>
                ))}
              </ul>
            </Card>
          </section>
        ))}
      </div>
    </>
  )
}
