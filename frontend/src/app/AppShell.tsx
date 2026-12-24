import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Menu } from 'lucide-react'
import { type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NavLink } from 'react-router'
import { toast, Toaster } from 'sonner'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetDescription, SheetTitle, SheetTrigger } from '@/components/ui/sheet'
import { api } from '../api/client'
import { useCompanySettings } from '../modules/company/useCompanySettings'
import { Logo } from '../components/Logo'
import { CompanySwitcher } from '../modules/tenancy/CompanySwitcher'
import { useCompanies } from '../modules/tenancy/useCompanies'
import { useMe } from '../modules/identity/useMe'
import { ViewAsBanner } from '../modules/platform/ViewAsBanner'
import { useTeam } from '../modules/employee/useTeam'
import { useOwnEmployee } from '../modules/selfservice/useOwnEmployee'
import { useInboxCount } from '../modules/workflow/useInboxCount'
import { Bell } from '../modules/notification/Bell'
import { setupGroupsFor } from '../modules/organization/setupSections'
import { meets, screenNeeds } from './moduleNeeds'
import { navGroups } from './nav'
import { ProfileMenu } from './ProfileMenu'

function Menu_({ close }: { close?: () => void }) {
  const { t } = useTranslation()
  const permissions = useCompanies().data?.permissions ?? []
  const modules = useCompanies().data?.modules ?? []
  const me = useMe().data
  const platformUser = me?.platformAdmin === true || me?.platformSupport === true
  const hasCompany = !!useCompanies().data?.activeId
  const waiting = useInboxCount().data ?? 0
  const hasTeam = (useTeam(hasCompany).data?.length ?? 0) > 0
  const hasEmployee = !!useOwnEmployee(hasCompany).data
  return (
    <nav aria-label={t('nav.label')} className="rail-scroll flex min-h-0 flex-1 flex-col gap-5 overflow-y-auto px-3 pt-2 pb-6">
      {navGroups.map((group, index) => {
        if (group.platform && !platformUser) return null
        const items = group.items.filter((item) => meets(screenNeeds[item.to], modules) && (!item.needsSetup || setupGroupsFor(permissions, modules).length > 0) && (!item.permission || permissions.includes(item.permission)) && (!item.needsCompany || hasCompany) && (!item.anyPermission || item.anyPermission.some((p) => permissions.includes(p)) || (item.orTeam && hasTeam)) && (!item.platformAdminOnly || me?.platformAdmin) && (!item.needsTeam || hasTeam) && (!item.needsEmployee || hasEmployee))
        if (items.length === 0) return null
        return (
          <div key={index} className="flex flex-col gap-0.5">
            {group.label && (
              <p className="px-3 pb-1.5 text-xs font-semibold text-rail-muted">
                {t(group.label)}
              </p>
            )}
            {items.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={!item.prefix}
                onClick={close}
                className={({ isActive }) =>
                  `relative flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium outline-none transition-colors focus-visible:ring-2 focus-visible:ring-highlight pointer-coarse:py-2.5 ${
                    isActive
                      ? 'bg-white/12 font-semibold text-white before:absolute before:inset-y-2 before:-start-3 before:w-1 before:rounded-e-full before:bg-highlight'
                      : 'text-rail-foreground hover:bg-white/7 hover:text-white'
                  }`
                }
              >
                <item.icon aria-hidden className="size-[1.125rem] shrink-0 opacity-85" />
                {t(item.label)}
                {item.badge === 'approvals' && waiting > 0 && (
                  <span className="ms-auto min-w-5 rounded-full bg-highlight px-1.5 text-center text-xs leading-5 font-bold text-highlight-foreground" aria-label={t('approvals.waitingCount', { count: waiting })}>
                    {waiting}
                  </span>
                )}
              </NavLink>
            ))}
          </div>
        )
      })}
    </nav>
  )
}

/** The company's own logo, when it has uploaded one. */
function CompanyLogo() {
  const { t } = useTranslation()
  const logoId = useCompanySettings().data?.logoId
  if (!logoId) return null
  return <img src={`/api/v1/company/logo?v=${logoId}`} alt={t('company.logoAlt')} className="h-8 max-w-28 object-contain" />
}

/** The frame around every signed-in screen: menu, company in use, bell and the profile menu (with sign out). */
export function AppShell({ product, name, email, children }: { product: string; name: string; email: string; children: ReactNode }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const signOut = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST('/api/v1/auth/logout')
      if (!response.ok) throw new Error('sign out failed')
    },
    onSuccess: async () => {
      queryClient.removeQueries({ predicate: (query) => !['me', 'system-info'].includes(String(query.queryKey[0])) })
      await queryClient.resetQueries({ queryKey: ['me'] })
    },
    onError: () => toast.error(t('error.unknown')),
  })

  return (
    <div className="flex min-h-svh bg-muted">
      <aside className="sticky top-0 hidden h-svh w-62 shrink-0 flex-col bg-rail text-white lg:flex">
        <div className="flex h-16 shrink-0 items-center px-5">
          <Logo name={product} onDark />
        </div>
        <Menu_ />
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <ViewAsBanner />
        <header className="sticky top-0 z-30 flex h-16 items-center gap-2 border-b bg-background px-3 sm:gap-3 sm:px-6">
          <Sheet open={open} onOpenChange={setOpen}>
            <SheetTrigger asChild>
              <Button variant="ghost" size="icon" className="lg:hidden" aria-label={t('nav.open')}>
                <Menu />
              </Button>
            </SheetTrigger>
            <SheetContent side="left" className="w-72 max-w-[85vw] gap-0 border-0 bg-rail text-white">
              <div className="flex h-16 shrink-0 items-center px-5">
                <SheetTitle className="text-white">
                  <Logo name={product} onDark />
                </SheetTitle>
                <SheetDescription className="sr-only">{t('nav.label')}</SheetDescription>
              </div>
              <Menu_ close={() => setOpen(false)} />
            </SheetContent>
          </Sheet>
          <CompanyLogo />
          <div className="min-w-0 flex-1">
            <CompanySwitcher />
          </div>
          <Bell />
          <ProfileMenu name={name} email={email} onSignOut={() => signOut.mutate()} busy={signOut.isPending} />
        </header>
        <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 pt-6 pb-12 sm:px-6 lg:px-8 lg:pt-8">{children}</main>
      </div>
      <Toaster position="top-center" richColors toastOptions={{ style: { fontFamily: 'var(--font-sans)', borderRadius: 'var(--radius)' } }} />
    </div>
  )
}
