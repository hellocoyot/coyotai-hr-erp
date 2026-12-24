import { useQuery } from '@tanstack/react-query'
import { FileText, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { LetterList } from './LetterList'
import { MakeLetterForm } from './MakeLetterForm'
import { EmptyState } from '../../components/EmptyState'

/** The letters made for one person, and the button to make another. */
export function EmployeeLettersTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const letters = useQuery({
    queryKey: ['employees', employeeId, 'letters'],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}/letters', { params: { path: { id: employeeId } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t('letters.tabAbout')}</p>
        <Button onClick={() => setOpen(true)}>
          <Plus />
          {t('letters.makeOne')}
        </Button>
      </div>
      {letters.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-24 w-full" />
        </div>
      )}
      {letters.isError && <p role="alert">{t('error.unknown')}</p>}
      {letters.isSuccess && letters.data.items.length === 0 && <EmptyState icon={FileText}>{t('letters.none')}</EmptyState>}
      {letters.isSuccess && letters.data.items.length > 0 && (
        <Card className="gap-0 overflow-hidden py-0">
          <LetterList items={letters.data.items} showPerson={false} />
        </Card>
      )}
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('letters.makeTitle', { name })}</SheetTitle>
          </SheetHeader>
          {open && <MakeLetterForm employeeId={employeeId} close={() => setOpen(false)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}
