import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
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
import { Button as PlainButton } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, controlClass, Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { useMe } from '../identity/useMe'
import { failure } from './usePlatform'
import { cn } from 'cn'

type Role = components['schemas']['PlatformPerson']['role']
type Person = components['schemas']['PlatformPerson']
const ROLES: Role[] = ['ADMIN', 'SUPPORT']

function AddPerson({ done }: { done: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('SUPPORT')
  const add = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/platform/v1/users', { body: { fullName, email, role } })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t('platform.team.added'))
      await queryClient.invalidateQueries({ queryKey: ['platform', 'team'] })
      done()
    },
  })
  return (
    <form
      noValidate
      className="flex flex-col gap-4 px-5 pb-6"
      onSubmit={(event) => {
        event.preventDefault()
        add.mutate()
      }}
    >
      <Field label={t('access.fullName')} value={fullName} onChange={(e) => setFullName(e.target.value)} />
      <Field label={t('fields.email')} type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
      <SelectField label={t('platform.team.role')} value={role} onChange={(e) => setRole(e.target.value as Role)}>
        {ROLES.map((value) => (
          <option key={value} value={value}>
            {t(`platform.team.roles.${value}`)}
          </option>
        ))}
      </SelectField>
      <p className="text-sm text-muted-foreground">{t(`platform.team.about.${role}`)}</p>
      {add.isError && (
        <p role="alert" className="text-sm text-destructive">
          {t(`error.${add.error.message}`, t('error.check'))}
        </p>
      )}
      <Button busy={add.isPending}>{t('platform.team.add')}</Button>
    </form>
  )
}

export function TeamPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [adding, setAdding] = useState(false)
  const [removing, setRemoving] = useState<Person | null>(null)
  const me = useMe().data
  const team = useQuery({
    queryKey: ['platform', 'team'],
    queryFn: async () => {
      const { data } = await api.GET('/api/platform/v1/users')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['platform', 'team'] })
  const change = useMutation({
    mutationFn: async ({ id, role }: { id: string; role: Role }) => {
      const { error, response } = await api.PUT('/api/platform/v1/users/{id}', {
        params: { path: { id } },
        body: { role },
      })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t('platform.team.changed'))
      await refresh()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      const { error, response } = await api.DELETE('/api/platform/v1/users/{id}', { params: { path: { id } } })
      const code = failure(error, response)
      if (code) throw new Error(code)
    },
    onSuccess: async () => {
      toast.success(t('platform.team.removed'))
      setRemoving(null)
      await refresh()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })

  return (
    <>
      <PageHeader
        title={t('platform.team.title')}
        description={t('platform.team.about.page')}
        action={
          <PlainButton onClick={() => setAdding(true)}>
            <Plus />
            {t('platform.team.add')}
          </PlainButton>
        }
      />
      {team.isPending && <Skeleton className="h-24 w-full" />}
      {team.isError && <p role="alert">{t('error.unknown')}</p>}
      {team.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          <ul className="divide-y">
            {team.data.map((person) => {
              const mine = person.email === me?.email
              return (
                <li key={person.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 sm:px-5">
                  <div className="min-w-0">
                    <p className="font-medium">
                      {person.fullName}
                      {mine && <span className="font-normal text-muted-foreground"> {t('platform.team.you')}</span>}
                    </p>
                    <p className="truncate text-sm text-muted-foreground">{person.email}</p>
                  </div>
                  <div className="flex items-center gap-2">
                    {person.status === 'INVITED' && <Badge variant="outline">{t('platform.team.invited')}</Badge>}
                    {mine ? (
                      <Badge variant="secondary">{t(`platform.team.roles.${person.role}`)}</Badge>
                    ) : (
                      <>
                        <select
                          aria-label={t('platform.team.roleOf', { name: person.fullName })}
                          className={cn(controlClass, 'w-auto')}
                          value={person.role}
                          disabled={change.isPending}
                          onChange={(e) => change.mutate({ id: person.id, role: e.target.value as Role })}
                        >
                          {ROLES.map((value) => (
                            <option key={value} value={value}>
                              {t(`platform.team.roles.${value}`)}
                            </option>
                          ))}
                        </select>
                        <PlainButton variant="outline" size="sm" onClick={() => setRemoving(person)}>
                          {t('access.remove')}
                        </PlainButton>
                      </>
                    )}
                  </div>
                </li>
              )
            })}
          </ul>
        </Card>
      )}

      <Sheet open={adding} onOpenChange={setAdding}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md">
          <SheetHeader>
            <SheetTitle>{t('platform.team.add')}</SheetTitle>
            <SheetDescription>{t('platform.team.addAbout')}</SheetDescription>
          </SheetHeader>
          {adding && <AddPerson done={() => setAdding(false)} />}
        </SheetContent>
      </Sheet>

      <AlertDialog open={removing !== null} onOpenChange={(open) => !open && setRemoving(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('platform.team.removeTitle', { name: removing?.fullName })}</AlertDialogTitle>
            <AlertDialogDescription>{t('platform.team.removeText')}</AlertDialogDescription>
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
