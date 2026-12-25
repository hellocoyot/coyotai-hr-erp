import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Search, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { ExportButton } from '../dataio/ExportButton'
import { PageHeader } from '../../components/PageHeader'
import { initials } from '../../app/initials'
import { useMe } from '../identity/useMe'
import { useCan } from '../tenancy/useCompanies'
import { InviteForm } from './InvitePanel'
import { RoleEditor } from './RoleEditor'
import { BUILTIN_ROLES } from './roleOptions'
import { useInvite } from './useInvite'

type Person = components['schemas']['Person']

// One row on a computer, a stacked card on a phone.
// On a phone the status sits top right beside the name, so nothing is stacked needlessly.
const columns =
  'grid grid-cols-[minmax(0,1fr)_auto] items-start gap-x-3 gap-y-2 px-4 py-3.5 sm:px-5 @2xl:grid-cols-[minmax(0,2fr)_minmax(0,1.5fr)_5.5rem_13.5rem] @2xl:items-center @2xl:gap-4'

export function People() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const canManage = useCan('members.manage')
  const canAssign = useCan('roles.manage')
  const me = useMe().data
  const [search, setSearch] = useState('')
  const [inviting, setInviting] = useState(false)
  const [editing, setEditing] = useState<Person | null>(null)
  const [removing, setRemoving] = useState<Person | null>(null)
  const inviteAgain = useInvite()
  const people = useQuery({
    queryKey: ['organization', 'people'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/people')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const roles = useQuery({
    queryKey: ['organization', 'roles'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/roles')
      if (!data) throw new Error('unavailable')
      return data.items
    },
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.POST('/api/v1/company/members/{id}/deactivate', {
        params: { path: { id } },
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('access.removedDone')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['organization', 'people'] }),
  })

  // Ready-made roles first, in their usual order, then the company's own.
  const rank = (builtin?: string) => {
    const index = BUILTIN_ROLES.findIndex((role) => role === builtin)
    return index < 0 ? BUILTIN_ROLES.length : index
  }
  const roleNames = (person: Person) =>
    [...person.roles]
      .sort((a, b) => rank(a.builtin) - rank(b.builtin))
      .map((r) => (r.builtin ? t(`access.builtin.${r.builtin}`) : roles.data?.find((c) => c.id === r.roleId)?.name))
      .filter((name): name is string => !!name)

  // Every typed word must be found, in any order, as in the employee list.
  const wanted = search.trim().toLowerCase().split(/\s+/)
  const shown = people.data?.filter((p) => wanted.every((word) => `${p.fullName} ${p.email}`.toLowerCase().includes(word))) ?? []

  return (
    <>
      <PageHeader
        title={t('setup.tabs.people')}
        description={t('access.subtitle')}
        action={
          <div className="flex flex-wrap gap-2">
            <ExportButton report="people" permission="members.view" />
            {canManage && (
              <Button onClick={() => setInviting(true)}>
                <UserPlus />
                {t('access.invite')}
              </Button>
            )}
          </div>
        }
      />
      {people.isPending && (
        <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-2">
          {[1, 2, 3].map((row) => (
            <Skeleton key={row} className="h-14 w-full" />
          ))}
        </div>
      )}
      {people.isError && <p role="alert">{t('error.unknown')}</p>}
      {people.isSuccess && (
        <Card className="@container gap-0 overflow-hidden py-0">
          <div className="relative border-b p-4 sm:px-5">
            <Search aria-hidden className="absolute start-7 top-1/2 size-4 -translate-y-1/2 text-muted-foreground sm:start-8" />
            <Input
              type="search"
              className="max-w-md ps-9"
              aria-label={t('access.search')}
              placeholder={t('access.search')}
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />
          </div>
          <div aria-hidden className={`${columns} hidden border-b bg-secondary text-xs font-semibold text-muted-foreground @2xl:grid`}>
            <span>{t('access.name')}</span>
            <span>{t('access.roles')}</span>
            <span>{t('access.status')}</span>
            <span className="text-end">{t('access.actions')}</span>
          </div>
          {shown.length === 0 && <p className="p-6 text-center text-muted-foreground">{t('access.noMatch')}</p>}
          <ul className="divide-y">
            {shown.map((person) => {
              const active = person.status === 'ACTIVE'
              const self = person.email === me?.email
              const names = roleNames(person)
              return (
                <li key={person.id} className={`${columns} transition-colors hover:bg-muted/50`}>
                  <div className="order-1 flex min-w-0 items-center gap-3">
                    <span aria-hidden className={`grid size-9 shrink-0 place-items-center rounded-full text-xs font-semibold ${active ? 'bg-accent text-accent-foreground' : 'bg-muted text-muted-foreground'}`}>
                      {initials(person.fullName)}
                    </span>
                    <div className="min-w-0">
                      <p className="font-semibold break-words">
                        {person.fullName}
                        {self && <span className="ms-2 text-xs font-normal text-muted-foreground">{t('access.you')}</span>}
                      </p>
                      <p className="truncate text-sm text-muted-foreground">{person.email}</p>
                    </div>
                  </div>
                  <div className="order-3 col-span-2 flex min-w-0 flex-wrap gap-1 ps-12 @2xl:order-2 @2xl:ps-0 @2xl:col-span-1">
                    {active && names.map((name) => <Badge key={name} variant="secondary">{name}</Badge>)}
                    {active && names.length === 0 && (
                      <span className="text-sm text-muted-foreground">{t('access.noRole')}</span>
                    )}
                  </div>
                  <div className="order-2 @2xl:order-3">
                    <Badge variant={active ? 'success' : 'outline'}>
                      {t(active ? 'access.active' : 'access.removed')}
                    </Badge>
                  </div>
                  <div className="order-4 col-span-2 ms-9 flex flex-wrap gap-1 @2xl:order-4 @2xl:col-span-1 @2xl:ms-0 @2xl:justify-end">
                    {active && canAssign && (
                      <Button variant="ghost" size="sm" onClick={() => setEditing(person)}>
                        {t('access.changeRoles')}
                      </Button>
                    )}
                    {active && canManage && !self && (
                      <Button variant="ghost" size="sm" className="text-destructive" onClick={() => setRemoving(person)}>
                        {t('access.remove')}
                      </Button>
                    )}
                    {!active && canManage && (
                      <Button
                        variant="ghost"
                        size="sm"
                        disabled={inviteAgain.isPending}
                        onClick={() => inviteAgain.mutate({ email: person.email, fullName: person.fullName })}
                      >
                        {t('access.inviteAgain')}
                      </Button>
                    )}
                  </div>
                </li>
              )
            })}
          </ul>
        </Card>
      )}

      <Sheet open={inviting} onOpenChange={setInviting}>
        <SheetContent className="w-full overflow-y-auto">
          <SheetHeader>
            <SheetTitle>{t('access.invite')}</SheetTitle>
            <SheetDescription>{t('access.inviteHint')}</SheetDescription>
          </SheetHeader>
          <InviteForm done={() => setInviting(false)} />
        </SheetContent>
      </Sheet>

      <Sheet open={!!editing} onOpenChange={(open) => !open && setEditing(null)}>
        <SheetContent className="w-full overflow-y-auto">
          <SheetHeader>
            <SheetTitle>{t('access.rolesOf', { name: editing?.fullName })}</SheetTitle>
            <SheetDescription>{t('access.limitedNote')}</SheetDescription>
          </SheetHeader>
          {editing && <RoleEditor person={editing} close={() => setEditing(null)} />}
        </SheetContent>
      </Sheet>

      <AlertDialog open={!!removing} onOpenChange={(open) => !open && setRemoving(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('access.confirmTitle', { name: removing?.fullName })}</AlertDialogTitle>
            <AlertDialogDescription>{t('access.confirmText')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('setup.cancel')}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" onClick={() => removing && remove.mutate(removing.id)}>
              {t('access.remove')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
