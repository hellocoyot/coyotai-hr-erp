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
import { controlClass, Field, SelectField } from '../../components/Form'
import { FormFooter } from '../../components/FormFooter'
import { PageHeader } from '../../components/PageHeader'
import { useMe } from '../identity/useMe'
import { PersonName } from './PersonName'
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
      className="flex flex-1 flex-col gap-4 px-5 pb-6"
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
      <p className="rounded-lg bg-secondary px-3.5 py-3 text-sm">{t(`platform.team.about.${role}`)}</p>
      <FormFooter
        busy={add.isPending}
        close={done}
        submit={t('platform.team.add')}
        problem={add.isError ? t(`error.${add.error.message}`, t('error.check')) : undefined}
      />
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
          <PlainButton className="max-sm:w-full" onClick={() => setAdding(true)}>
            <Plus aria-hidden />
            {t('platform.team.add')}
          </PlainButton>
        }
      />
      {team.isPending && (
        <div role="status" aria-label={t('app.loading')}>
          <Skeleton className="h-32 w-full" />
        </div>
      )}
      {team.isError && <p role="alert">{t('error.unknown')}</p>}
      {team.isSuccess && (
        <Card className="gap-0 overflow-hidden py-0">
          <div aria-hidden className="flex justify-between border-b bg-muted/70 px-5 py-2.5 text-xs font-semibold text-muted-foreground max-sm:hidden">
            <span>{t('access.name')}</span>
            <span className="w-[17.5rem]">{t('platform.team.role')}</span>
          </div>
          <ul className="divide-y">
            {team.data.map((person) => {
              const mine = person.email === me?.email
              return (
                <li key={person.id} className="flex flex-wrap items-center gap-x-4 gap-y-3 px-4 py-3.5 transition-colors hover:bg-muted/50 sm:flex-nowrap sm:px-5">
                  <PersonName name={person.fullName} email={person.email} note={mine && t('platform.team.you')} />
                  {person.status === 'INVITED' && <Badge variant="warning">{t('platform.team.invited')}</Badge>}
                  <div className="flex shrink-0 items-center gap-2 max-sm:w-full max-sm:ps-[3.25rem] sm:w-[17.5rem]">
                    {mine ? (
                      <Badge variant="secondary">{t(`platform.team.roles.${person.role}`)}</Badge>
                    ) : (
                      <>
                        <select
                          aria-label={t('platform.team.roleOf', { name: person.fullName })}
                          className={cn(controlClass, 'w-auto min-w-0 flex-1')}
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
                        <PlainButton variant="ghost" size="sm" className="text-destructive" onClick={() => setRemoving(person)}>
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
