import { useQuery } from '@tanstack/react-query'
import { Mail, Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { LetterList } from './LetterList'
import { MakeLetterForm } from './MakeLetterForm'
import { SectionCard } from '../../components/SectionCard'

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
      <SectionCard
        icon={Mail}
        title={t('letters.title')}
        about={t('letters.tabAbout')}
        padded={false}
        action={
          <Button onClick={() => setOpen(true)}>
            <Plus aria-hidden />
            {t('letters.makeOne')}
          </Button>
        }
      >
        {letters.isPending && (
          <div role="status" aria-label={t('app.loading')} className="p-4 sm:p-5">
            <Skeleton className="h-16 w-full" />
          </div>
        )}
        {letters.isError && <p role="alert" className="p-4 sm:p-5">{t('error.unknown')}</p>}
        {letters.isSuccess && letters.data.items.length === 0 && <p className="px-5 py-8 text-center text-sm text-muted-foreground">{t('letters.none')}</p>}
        {letters.isSuccess && letters.data.items.length > 0 && <LetterList items={letters.data.items} showPerson={false} />}
      </SectionCard>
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
