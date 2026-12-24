import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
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
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'
import { RoleEditor } from '../access/RoleEditor'
import { BUILTIN_ROLES } from '../access/roleOptions'

type Person = components['schemas']['Person']

/** The Access tab of an employee: can they sign in, who invited them, their roles. For people who manage access. */
export function SignInTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [confirmLink, setConfirmLink] = useState(false)
  const [removing, setRemoving] = useState(false)
  const [editingRoles, setEditingRoles] = useState(false)
  const view = useQuery({
    queryKey: ['employees', employeeId, 'sign-in'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees/{id}/sign-in', { params: { path: { id: employeeId } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const roleList = useQuery({
    queryKey: ['organization', 'roles'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/access/roles')
      if (!data) throw new Error('unavailable')
      return data.items
    },
    enabled: !!view.data?.membershipId,
  })
  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ['employees'] })
    await queryClient.invalidateQueries({ queryKey: ['organization', 'people'] })
  }
  const failed = (error: Error) => toast.error(t(`error.${error.message}`, t('error.unknown')))

  const invite = useMutation({
    mutationFn: async (confirm: boolean) => {
      const { data, error, response } = await api.POST('/api/v1/employees/{id}/sign-in/invite', {
        params: { path: { id: employeeId } },
        body: { confirmLink: confirm },
      })
      if (!data) throw new Error(errorCode(error) || String(response.status))
      return data
    },
    onSuccess: (outcome) => {
      if (outcome.result === 'CONFIRM_NEEDED') {
        setConfirmLink(true)
        return
      }
      setConfirmLink(false)
      const email = outcome.accountEmail ?? ''
      toast.success(t(`employees.signIn.${outcome.result === 'SENT' ? 'sent' : outcome.result === 'LINKED' ? 'linked' : 'restored'}`, { email }))
    },
    onError: failed,
    onSettled: refresh,
  })
  const resend = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/employees/{id}/sign-in/resend', { params: { path: { id: employeeId } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.signIn.resent')),
    onError: failed,
    onSettled: refresh,
  })
  const remove = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/employees/{id}/sign-in/remove', { params: { path: { id: employeeId } } })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.signIn.removedDone')),
    onError: failed,
    onSettled: async () => {
      setRemoving(false)
      await refresh()
    },
  })

  if (view.isPending) {
    return <Skeleton role="status" aria-label={t('employees.signIn.loading')} className="h-40 w-full" />
  }
  if (view.isError) return <p role="alert">{t('error.unknown')}</p>
  const v = view.data
  const email = v.inviteEmail ?? ''
  const busy = invite.isPending || resend.isPending || remove.isPending
  const rank = (builtin?: string) => {
    const index = BUILTIN_ROLES.findIndex((role) => role === builtin)
    return index < 0 ? BUILTIN_ROLES.length : index
  }
  const roleNames = [...v.roles]
    .sort((a, b) => rank(a.builtin) - rank(b.builtin))
    .map((r) => (r.builtin ? t(`access.builtin.${r.builtin}`) : roleList.data?.find((c) => c.id === r.roleId)?.name))
    .filter((roleName): roleName is string => !!roleName)
  const person: Person | null = v.membershipId
    ? { id: v.membershipId, email: v.accountEmail ?? '', fullName: v.accountName ?? name, status: 'ACTIVE', roles: v.roles }
    : null
  const startInvite = () => (v.existingAccountEmail ? setConfirmLink(true) : invite.mutate(false))

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex flex-wrap items-center gap-2">
          {t('employees.signIn.title')}
          <Badge variant={v.state === 'ACTIVE' ? 'success' : v.state === 'INVITED' ? 'warning' : 'outline'}>{t(`employees.signIn.states.${v.state}`)}</Badge>
        </CardTitle>
        <CardDescription>{t('employees.signIn.about')}</CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        {v.state === 'NONE' && (
          <>
            <p>{t('employees.signIn.none', { name })}</p>
            <p className="text-sm text-muted-foreground">
              {v.inviteEmail ? t('employees.signIn.invitedTo', { email }) : t('employees.signIn.noEmail')}
            </p>
            {v.existingAccountEmail && (
              <p className="text-sm text-muted-foreground">{t('employees.signIn.existing', { email: v.existingAccountEmail, name })}</p>
            )}
            {v.canManage && v.inviteEmail && (
              <div>
                <Button disabled={busy} onClick={startInvite}>
                  {t(v.existingAccountEmail ? 'employees.signIn.link' : 'employees.signIn.invite')}
                </Button>
              </div>
            )}
          </>
        )}
        {v.state === 'INVITED' && (
          <>
            <p>{t('employees.signIn.invited', { email: v.accountEmail, name })}</p>
            {v.canManage && (
              <div className="flex flex-wrap gap-2">
                <Button variant="outline" disabled={busy} onClick={() => resend.mutate()}>
                  {t('employees.signIn.resend')}
                </Button>
              </div>
            )}
          </>
        )}
        {v.state === 'ACTIVE' && <p>{t('employees.signIn.active', { email: v.accountEmail, name })}</p>}
        {v.state === 'REMOVED' && (
          <>
            <p>{t('employees.signIn.removed')}</p>
            {v.canManage && (
              <div>
                <Button disabled={busy} onClick={() => invite.mutate(false)}>
                  {t('employees.signIn.restore')}
                </Button>
              </div>
            )}
          </>
        )}

        {person && (
          <div className="flex flex-col gap-2 border-t pt-4">
            <h3 className="text-sm font-semibold">{t('employees.signIn.roles')}</h3>
            <div className="flex flex-wrap gap-1">
              {roleNames.map((roleName) => (
                <Badge key={roleName} variant="secondary">{roleName}</Badge>
              ))}
              {roleNames.length === 0 && <span className="text-sm text-muted-foreground">{t('employees.signIn.basicOnly')}</span>}
            </div>
            <div className="flex flex-wrap gap-2">
              {v.canRoles && (
                <Button variant="outline" onClick={() => setEditingRoles(true)}>
                  {t('employees.signIn.changeRoles')}
                </Button>
              )}
              {v.canManage && (
                <Button variant="ghost" className="text-destructive" disabled={busy} onClick={() => setRemoving(true)}>
                  {t('employees.signIn.remove')}
                </Button>
              )}
            </div>
          </div>
        )}
      </CardContent>

      <AlertDialog open={confirmLink} onOpenChange={setConfirmLink}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('employees.signIn.linkTitle', { name })}</AlertDialogTitle>
            <AlertDialogDescription>{t('employees.signIn.linkText', { email: v.existingAccountEmail ?? email, name })}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('setup.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => invite.mutate(true)}>{t('employees.signIn.linkConfirm')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog open={removing} onOpenChange={setRemoving}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('employees.signIn.removeTitle', { name })}</AlertDialogTitle>
            <AlertDialogDescription>{t('employees.signIn.removeText')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('setup.cancel')}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" onClick={() => remove.mutate()}>
              {t('employees.signIn.removeConfirm')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <Sheet open={editingRoles} onOpenChange={setEditingRoles}>
        <SheetContent className="w-full overflow-y-auto">
          <SheetHeader>
            <SheetTitle>{t('access.rolesOf', { name })}</SheetTitle>
            <SheetDescription>{t('access.limitedNote')}</SheetDescription>
          </SheetHeader>
          {editingRoles && person && (
            <RoleEditor
              person={person}
              close={() => {
                setEditingRoles(false)
                void refresh()
              }}
            />
          )}
        </SheetContent>
      </Sheet>
    </Card>
  )
}
