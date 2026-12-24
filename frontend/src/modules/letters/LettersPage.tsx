import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { FilePlus2, FileText } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { SelectField } from '../../components/Form'
import { Pager } from '../../components/Pager'
import { PageHeader } from '../../components/PageHeader'
import { ExportButton } from '../dataio/ExportButton'
import { BulkLetters } from './BulkLetters'
import { LetterList } from './LetterList'
import { KINDS, type Kind } from './letterValues'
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
            <Button onClick={() => setBulk(true)}>
              <FilePlus2 aria-hidden />
              {t('letters.makeSeveral')}
            </Button>
          </div>
        }
      />
      <Card className="gap-0 overflow-hidden py-0">
        <div className="border-b p-4 sm:px-5">
          <div className="sm:max-w-xs">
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
        </div>
        {letters.isPending && (
          <div role="status" aria-label={t('app.loading')} className="p-5">
            <Skeleton className="h-32 w-full" />
          </div>
        )}
        {letters.isError && <p role="alert" className="p-5">{t('error.unknown')}</p>}
        {letters.isSuccess && letters.data.items.length === 0 && (
          <div className="p-5">
            <EmptyState icon={FileText}>{t('letters.none')}</EmptyState>
          </div>
        )}
        {letters.isSuccess && letters.data.items.length > 0 && <LetterList items={letters.data.items} showPerson />}
        <Pager page={page} pages={pages} onPage={setPage} />
      </Card>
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
