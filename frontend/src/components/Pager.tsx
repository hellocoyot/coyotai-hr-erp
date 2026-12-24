import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'

/** Previous and Next under a list, with the page in between. Nothing when everything fits on one page. */
export function Pager({ page, pages, onPage }: { page: number; pages: number; onPage: (page: number) => void }) {
  const { t } = useTranslation()
  if (pages <= 1) return null
  return (
    <nav aria-label={t('employees.pages')} className="flex items-center justify-between gap-3 border-t px-4 py-3 sm:px-5">
      <Button variant="outline" size="sm" disabled={page === 0} onClick={() => onPage(page - 1)}>
        {t('employees.previous')}
      </Button>
      <span className="text-sm text-muted-foreground tabular-nums">{t('employees.pageOf', { page: page + 1, pages })}</span>
      <Button variant="outline" size="sm" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
        {t('employees.next')}
      </Button>
    </nav>
  )
}
