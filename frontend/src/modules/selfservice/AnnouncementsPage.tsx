import { useTranslation } from 'react-i18next'
import { PageHeader } from '../../components/PageHeader'

/** Me → Announcements. Posting them is step 1.9; until then this page is empty. */
export function AnnouncementsPage() {
  const { t } = useTranslation()
  return (
    <div className="flex flex-col gap-5">
      <PageHeader title={t('me.announcements.title')} description={t('me.announcements.about')} />
      <p className="text-sm text-muted-foreground">{t('me.announcements.none')}</p>
    </div>
  )
}
