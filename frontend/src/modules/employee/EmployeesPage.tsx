import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useCan } from '../tenancy/useCompanies'
import { Avatar } from './Avatar'
import { EmployeeForm } from './EmployeeForm'

const SIZE = 25

/** People → Employees: search, page through, add. */
export function EmployeesPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const canCreate = useCan('employee.create')
  const canInvite = useCan('members.manage')
  const [typed, setTyped] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [adding, setAdding] = useState(false)
  // Wait for a pause in typing before asking the server.
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(typed.trim())
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [typed])
  const list = useQuery({
    queryKey: ['employees', 'list', search, page],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: search || undefined, page, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
    placeholderData: keepPreviousData,
  })
  const pages = list.data ? Math.max(1, Math.ceil(list.data.total / SIZE)) : 1

  return (
    <>
      <PageHeader
        title={t('employees.title')}
        description={t('employees.subtitle')}
        action={
          canCreate && (
            <Button onClick={() => setAdding(true)}>
              <Plus />
              {t('employees.add')}
            </Button>
          )
        }
      />
      <Input
        type="search"
        className="max-w-sm bg-background"
        aria-label={t('employees.search')}
        placeholder={t('employees.search')}
        value={typed}
        onChange={(event) => setTyped(event.target.value)}
      />
      {list.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-16 w-full" />
          ))}
        </div>
      )}
      {list.isError && <p role="alert">{t('error.unknown')}</p>}
      {list.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          {list.data.items.length === 0 && (
            <p className="p-8 text-center text-muted-foreground">{t(search ? 'employees.noMatch' : 'employees.empty')}</p>
          )}
          <ul className="divide-y">
            {list.data.items.map((e) => (
              <li key={e.id}>
                <Link to={`/people/employees/${e.id}`} className="flex items-center gap-3 px-4 py-3 hover:bg-secondary/60 focus-visible:bg-secondary/60 focus-visible:outline-none">
                  <Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} />
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium">{e.name}</p>
                    <p className="truncate text-sm text-muted-foreground">{[e.employeeNumber, e.workEmail, e.contactNumber].filter(Boolean).join(' · ')}</p>
                  </div>
                </Link>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {list.isSuccess && list.data.total > SIZE && (
        <nav aria-label={t('employees.pages')} className="flex items-center justify-between gap-3">
          <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
            {t('employees.previous')}
          </Button>
          <span className="text-sm text-muted-foreground">{t('employees.pageOf', { page: page + 1, pages })}</span>
          <Button variant="outline" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            {t('employees.next')}
          </Button>
        </nav>
      )}

      <Sheet open={adding} onOpenChange={setAdding}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('employees.add')}</SheetTitle>
          </SheetHeader>
          {adding && <EmployeeForm canInvite={canInvite} close={() => setAdding(false)} created={(id) => navigate(`/people/employees/${id}`)} />}
        </SheetContent>
      </Sheet>
    </>
  )
}
