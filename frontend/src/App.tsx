import { useTranslation } from 'react-i18next'
import { Route, Routes } from 'react-router'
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
  return (
    <Routes>
      <Route path="/set-password" element={<SetPasswordPage product={product} />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage product={product} />} />
      {me.data && <Route path="/setup/:section?" element={<SetupPage product={product} />} />}
      <Route
        path="*"
        element={
          me.data ? (
            <HomePage product={product} name={me.data.fullName} email={me.data.email} />
          ) : (
            <LoginPage product={product} />
          )
        }
      />
    </Routes>
  )
}
