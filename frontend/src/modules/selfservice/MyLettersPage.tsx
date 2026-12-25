import { useQuery } from '@tanstack/react-query'
import { Download, FileText } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { type Column, DataTable } from '../../components/DataTable'
import { EmptyState } from '../../components/EmptyState'
import { IconTile } from '../../components/IconTile'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'

type Letter = components['schemas']['LetterView']

/** Me → My letters: every letter HR made for me, the latest on top, with a download. */
export function MyLettersPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const letters = useQuery({
    queryKey: ['me', 'letters'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/me/letters')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const columns: Column<Letter>[] = [
    {
      key: 'letter',
      head: t('letters.col.letter'),
      main: true,
      cell: (l) => (
        <span className="flex items-center gap-3.5">
          <IconTile icon={FileText} />
          <span className="min-w-0 font-semibold break-words">{t(`letters.kind.${l.kind}`)}</span>
        </span>
      ),
    },
    { key: 'reference', head: t('letters.col.reference'), cell: (l) => <span className="break-words">{l.reference}</span> },
    { key: 'date', head: t('letters.col.date'), cell: (l) => <span className="whitespace-nowrap">{formatDate(l.issuedOn, dateFormat)}</span> },
    {
      key: 'download',
      head: t('letters.col.download'),
      full: true,
      cell: (l) => (
        <Button asChild variant="outline" size="sm">
          <a href={`/api/v1/me/letters/${l.id}/file`} download aria-label={t('letters.download', { reference: l.reference })}>
            <Download aria-hidden />
            {t('letters.col.download')}
          </a>
        </Button>
      ),
    },
  ]
  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.letters.title')} description={t('me.letters.about')} />
      {letters.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {letters.isError && <p role="alert">{t('error.unknown')}</p>}
      {letters.isSuccess && letters.data.items.length === 0 && <EmptyState icon={FileText}>{t('me.letters.none')}</EmptyState>}
      {letters.isSuccess && letters.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <DataTable label={t('me.letters.title')} columns={columns} rows={letters.data.items} rowKey={(l) => l.id} />
        </Card>
      )}
    </div>
  )
}
