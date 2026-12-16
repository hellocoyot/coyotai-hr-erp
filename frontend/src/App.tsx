import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Route, Routes } from 'react-router'
import { AppShell } from './app/AppShell'
import { ForgotPasswordPage } from './modules/identity/ForgotPasswordPage'
import { LoginPage } from './modules/identity/LoginPage'
import { SetPasswordPage } from './modules/identity/SetPasswordPage'
import { useMe } from './modules/identity/useMe'
import { SetupPage } from './modules/organization/SetupPage'
import { HomePage } from './modules/system/HomePage'
import { useProductName } from './modules/system/useProductName'

export default function App() {
  const { t } = useTranslation()
  const product = useProductName()
  const me = useMe()

  if (me.isPending) return <p className="p-6 text-center">{t('app.loading')}</p>
  if (me.isError) {
    return (
      <p role="alert" className="p-6 text-center">
        {t('app.unreachable')}
      </p>
    )
  }
  const signedIn = me.data
  const inShell = (page: ReactNode) => (
    <AppShell product={product} name={signedIn!.fullName}>
      {page}
    </AppShell>
  )
  return (
    <Routes>
      <Route path="/set-password" element={<SetPasswordPage product={product} />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage product={product} />} />
      {signedIn && <Route path="/setup/:section?" element={inShell(<SetupPage />)} />}
      <Route
        path="*"
        element={
          signedIn ? (
            inShell(<HomePage name={signedIn.fullName} email={signedIn.email} />)
          ) : (
            <LoginPage product={product} />
          )
        }
      />
    </Routes>
  )
}
