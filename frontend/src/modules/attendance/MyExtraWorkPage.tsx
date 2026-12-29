import { AlarmClockPlus } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { EmptyState } from '../../components/EmptyState'
import { PageHeader } from '../../components/PageHeader'
import { ExtraWorkDetail } from './ExtraWorkDetail'
import { ExtraWorkLines } from './ExtraWorkLines'
import { useMyExtraWork } from './useMyExtraWork'

/** Me → Extra work: what my manager or HR asked me to work, the latest first. Tap a line to accept or decline it. */
export function MyExtraWorkPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const shown = params.get('open')
  const list = useMyExtraWork()
  const close = () => setParams({}, { replace: true })
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('time.extra.title')} description={t('time.extra.aboutMine')} />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.data?.length === 0 && <EmptyState icon={AlarmClockPlus}>{t('time.extra.noneMine')}</EmptyState>}
      {!!list.data?.length && (
        <Card className="gap-0 overflow-hidden py-0">
          <ExtraWorkLines items={list.data} open={(id) => setParams({ open: id })} />
        </Card>
      )}
      <Sheet open={!!shown} onOpenChange={(open) => !open && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('time.extra.title')}</SheetTitle>
          </SheetHeader>
          {shown && <ExtraWorkDetail key={shown} id={shown} mine close={close} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}
