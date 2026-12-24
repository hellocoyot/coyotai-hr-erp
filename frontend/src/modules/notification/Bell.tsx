import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bell as BellIcon } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetTrigger } from '@/components/ui/sheet'
import { api } from '../../api/client'
import { formatDate, formatTime } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { useCompanies } from '../tenancy/useCompanies'

/** The bell in the top bar: a count of unread messages and a panel with the latest. */
export function Bell() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const active = useCompanies().data?.activeId
  const settings = useCompanySettings().data

  const count = useQuery({
    queryKey: ['notifications', 'count'],
    enabled: !!active,
    refetchInterval: 30_000,
    queryFn: async () => (await api.GET('/api/v1/notifications/unread-count')).data?.count ?? 0,
  })
  const list = useQuery({
    queryKey: ['notifications', 'list'],
    enabled: open && !!active,
    queryFn: async () => (await api.GET('/api/v1/notifications', { params: { query: { size: 30 } } })).data,
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['notifications'] })
  const read = useMutation({
    mutationFn: async (id: string) => {
      await api.POST('/api/v1/notifications/{id}/read', { params: { path: { id } } })
    },
    onSuccess: refresh,
  })
  const readAll = useMutation({
    mutationFn: async () => {
      await api.POST('/api/v1/notifications/read-all')
    },
    onSuccess: refresh,
  })

  if (!active) return null
  const unread = count.data ?? 0
  const when = (iso: string) => {
    const date = new Date(iso)
    return `${formatDate(date, settings?.dateFormat ?? 'DAY_MONTH_YEAR')}, ${formatTime(date, settings?.timeFormat ?? 'H12')}`
  }

  return (
    <Sheet open={open} onOpenChange={setOpen}>
      <SheetTrigger asChild>
        <Button variant="ghost" size="icon" className="relative text-foreground" aria-label={t('notifications.open', { count: unread })}>
          <BellIcon />
          {unread > 0 && (
            <span
              aria-hidden
              className="absolute -end-0.5 -top-0.5 flex min-w-4.5 items-center justify-center rounded-full bg-highlight px-1 text-[0.6875rem] leading-4.5 font-bold text-highlight-foreground"
            >
              {unread > 99 ? '99+' : unread}
            </span>
          )}
        </Button>
      </SheetTrigger>
      <SheetContent side="right" className="w-full gap-0 sm:max-w-sm">
        <SheetHeader className="border-b">
          <SheetTitle>{t('notifications.title')}</SheetTitle>
          <SheetDescription className="sr-only">{t('notifications.about')}</SheetDescription>
        </SheetHeader>
        <div className="flex items-center justify-between border-b px-5 py-2 text-sm">
          <Button variant="ghost" size="sm" className="-ms-3" disabled={unread === 0 || readAll.isPending} onClick={() => readAll.mutate()}>
            {t('notifications.readAll')}
          </Button>
          <Link to="/notifications/settings" onClick={() => setOpen(false)} className="text-sm font-semibold text-primary underline-offset-4 hover:underline">
            {t('notifications.settings')}
          </Link>
        </div>
        <div className="flex-1 overflow-y-auto">
          {list.isPending && <p className="p-4 text-sm text-muted-foreground">{t('app.loading')}</p>}
          {list.data && list.data.items.length === 0 && (
            <p className="p-8 text-center text-sm text-muted-foreground">{t('notifications.none')}</p>
          )}
          <ul className="divide-y">
            {list.data?.items.map((item) => (
              <li key={item.id}>
                <button
                  type="button"
                  className="flex w-full flex-col gap-0.5 px-5 py-3.5 text-start text-sm outline-none hover:bg-accent/60 focus-visible:bg-accent"
                  onClick={() => {
                    if (!item.read) read.mutate(item.id)
                    if (item.link) {
                      setOpen(false)
                      void navigate(item.link)
                    }
                  }}
                >
                  <span className="flex items-center gap-2 font-medium">
                    {!item.read && <span aria-label={t('notifications.unread')} className="size-2 shrink-0 rounded-full bg-primary" />}
                    {item.title}
                  </span>
                  <span className="whitespace-pre-line text-muted-foreground">{item.body.replace(/\n{2,}/g, '\n')}</span>
                  <span className="text-xs text-muted-foreground">{when(item.createdAt)}</span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      </SheetContent>
    </Sheet>
  )
}
