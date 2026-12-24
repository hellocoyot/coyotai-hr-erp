import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { ExportButton } from '../dataio/ExportButton'
import { BulkLetters } from './BulkLetters'
import { LetterList } from './LetterList'
import { KINDS, type Kind } from './letterValues'
import { FileText } from 'lucide-react'
import { EmptyState } from '../../components/EmptyState'

const SIZE = 25

/** People → Letters: every letter made, with a way to make the same letter for several people. */
export function LettersPage() {
  const { t } = useTranslation()
  const [kind, setKind] = useState<'' | Kind>('')
  const [page, setPage] = useState(0)
  const [bulk, setBulk] = useState(false)
  const letters = useQuery({
    queryKey: ['letters', 'list', kind, page],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/letters', { params: { query: { kind: kind || undefined, page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
    placeholderData: keepPreviousData,
  })
  const pages = letters.data ? Math.max(1, Math.ceil(letters.data.total / SIZE)) : 1
  return (
    <>
      <PageHeader
        title={t('letters.title')}
        description={t('letters.about')}
        action={
          <div className="flex flex-wrap gap-2">
            <ExportButton report="letters" permission="letters.generate" filters={{ kind }} />
            <Button onClick={() => setBulk(true)}>{t('letters.makeSeveral')}</Button>
          </div>
        }
      />
      <div className="max-w-xs">
        <SelectField
          label={t('letters.kindLabel')}
          value={kind}
          onChange={(event) => {
            setKind(event.target.value as '' | Kind)
            setPage(0)
          }}
        >
          <option value="">{t('letters.allKinds')}</option>
          {KINDS.map((k) => (
            <option key={k} value={k}>
              {t(`letters.kind.${k}`)}
            </option>
          ))}
        </SelectField>
      </div>
      {letters.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {letters.isError && <p role="alert">{t('error.unknown')}</p>}
      {letters.isSuccess && letters.data.items.length === 0 && <EmptyState icon={FileText}>{t('letters.none')}</EmptyState>}
      {letters.isSuccess && letters.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <LetterList items={letters.data.items} showPerson />
        </Card>
      )}
      {pages > 1 && (
        <div className="flex items-center justify-between gap-2">
          <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
            {t('employees.previous')}
          </Button>
          <span className="text-sm text-muted-foreground">{t('employees.pageOf', { page: page + 1, pages })}</span>
          <Button variant="outline" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            {t('employees.next')}
          </Button>
        </div>
      )}
      <Sheet open={bulk} onOpenChange={setBulk}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('letters.makeSeveral')}</SheetTitle>
          </SheetHeader>
          {bulk && <BulkLetters close={() => setBulk(false)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
