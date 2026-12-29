import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Route, Routes } from 'react-router'
import { AppShell } from './app/AppShell'
import { ModuleScreen } from './app/ModuleScreen'
import { ForgotPasswordPage } from './modules/identity/ForgotPasswordPage'
import { LoginPage } from './modules/identity/LoginPage'
import { SetPasswordPage } from './modules/identity/SetPasswordPage'
import { useMe } from './modules/identity/useMe'
import { CompaniesPage } from './modules/platform/CompaniesPage'
import { CompanyPage } from './modules/platform/CompanyPage'
import { JobsPage } from './modules/platform/JobsPage'
import { LogPage } from './modules/platform/LogPage'
import { PlansPage } from './modules/platform/PlansPage'
import { TeamPage } from './modules/platform/TeamPage'
import { UsagePage } from './modules/platform/UsagePage'
import { ReportsPage } from './modules/reports/ReportsPage'
import { ApprovalsPage } from './modules/workflow/ApprovalsPage'
import { MyRequestsPage } from './modules/workflow/MyRequestsPage'
import { PreferencesPage } from './modules/notification/PreferencesPage'
import { SetupPage } from './modules/organization/SetupPage'
import { EmployeePage } from './modules/employee/EmployeePage'
import { EmployeesPage } from './modules/employee/EmployeesPage'
import { LettersPage } from './modules/letters/LettersPage'
import { TeamPage as MyTeamPage } from './modules/employee/TeamPage'
import { DashboardPage } from './modules/dashboard/DashboardPage'
import { HomePage } from './modules/system/HomePage'
import { MyTimePage } from './modules/attendance/MyTimePage'
import { LeaveCalendarPage } from './modules/leave/LeaveCalendarPage'
import { MyLeavePage } from './modules/leave/MyLeavePage'
import { PunchPage } from './modules/attendance/PunchPage'
import { PunchesPage } from './modules/attendance/PunchesPage'
import { TeamLeavePage } from './modules/leave/TeamLeavePage'
import { AttendancePage } from './modules/attendance/AttendancePage'
import { ExtraWorkPage } from './modules/attendance/ExtraWorkPage'
import { MyAttendancePage } from './modules/attendance/MyAttendancePage'
import { MyExtraWorkPage } from './modules/attendance/MyExtraWorkPage'
import { AnnouncementsPage } from './modules/selfservice/AnnouncementsPage'
import { MyDocumentsPage } from './modules/selfservice/MyDocumentsPage'
import { MyLettersPage } from './modules/selfservice/MyLettersPage'
import { MyProfilePage } from './modules/selfservice/MyProfilePage'
import { PoliciesPage } from './modules/selfservice/PoliciesPage'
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
    <AppShell product={product} name={signedIn!.fullName} email={signedIn!.email}>
      {page}
    </AppShell>
  )
  const home = signedIn && <HomePage name={signedIn.fullName} email={signedIn.email} />
  // A screen of a module that is off for the company: the Home page instead.
  const moduleScreen = (path: string, page: ReactNode) => inShell(<ModuleScreen path={path} home={home}>{page}</ModuleScreen>)
  return (
    <Routes>
      <Route path="/set-password" element={<SetPasswordPage product={product} />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage product={product} />} />
      {signedIn && <Route path="/people/dashboard" element={moduleScreen('/people/dashboard', <DashboardPage />)} />}
      {signedIn && <Route path="/people/employees" element={inShell(<EmployeesPage />)} />}
      {signedIn && <Route path="/people/letters" element={moduleScreen('/people/letters', <LettersPage />)} />}
      {signedIn && <Route path="/people/team" element={inShell(<MyTeamPage />)} />}
      {signedIn && <Route path="/people/employees/:id" element={inShell(<EmployeePage />)} />}
      {signedIn && <Route path="/reports/:code?" element={moduleScreen('/reports', <ReportsPage />)} />}
      {signedIn && <Route path="/approvals/:id?" element={inShell(<ApprovalsPage />)} />}
      {signedIn && <Route path="/me/profile" element={moduleScreen('/me/profile', <MyProfilePage />)} />}
      {signedIn && <Route path="/me/documents" element={moduleScreen('/me/documents', <MyDocumentsPage />)} />}
      {signedIn && <Route path="/me/letters" element={moduleScreen('/me/letters', <MyLettersPage />)} />}
      {signedIn && <Route path="/me/policies" element={moduleScreen('/me/policies', <PoliciesPage />)} />}
      {signedIn && <Route path="/me/announcements" element={moduleScreen('/me/announcements', <AnnouncementsPage />)} />}
      {signedIn && <Route path="/me/leave" element={moduleScreen('/me/leave', <MyLeavePage />)} />}
      {signedIn && <Route path="/me/time" element={moduleScreen('/me/time', <MyTimePage />)} />}
      {signedIn && <Route path="/me/punch" element={moduleScreen('/me/punch', <PunchPage />)} />}
      {signedIn && <Route path="/me/attendance" element={moduleScreen('/me/attendance', <MyAttendancePage />)} />}
      {signedIn && <Route path="/me/extra-work" element={moduleScreen('/me/extra-work', <MyExtraWorkPage />)} />}
      {signedIn && <Route path="/people/extra-work" element={moduleScreen('/people/extra-work', <ExtraWorkPage />)} />}
      {signedIn && <Route path="/people/leave" element={moduleScreen('/people/leave', <TeamLeavePage />)} />}
      {signedIn && <Route path="/people/leave/calendar" element={moduleScreen('/people/leave', <LeaveCalendarPage />)} />}
      {signedIn && <Route path="/people/punches" element={moduleScreen('/people/punches', <PunchesPage />)} />}
      {signedIn && <Route path="/people/attendance" element={moduleScreen('/people/attendance', <AttendancePage />)} />}
      {signedIn && <Route path="/me/requests/:id?" element={inShell(<MyRequestsPage />)} />}
      {signedIn && <Route path="/notifications/settings" element={inShell(<PreferencesPage />)} />}
      {signedIn && <Route path="/setup/:section?" element={inShell(<SetupPage />)} />}
      {(signedIn?.platformAdmin || signedIn?.platformSupport) && (
        <>
          <Route path="/platform/companies" element={inShell(<CompaniesPage />)} />
          <Route path="/platform/companies/:id" element={inShell(<CompanyPage />)} />
          <Route path="/platform/plans" element={inShell(<PlansPage />)} />
          <Route path="/platform/usage" element={inShell(<UsagePage />)} />
          <Route path="/platform/log" element={inShell(<LogPage />)} />
          <Route path="/platform/jobs" element={inShell(<JobsPage />)} />
          {signedIn.platformAdmin && <Route path="/platform/team" element={inShell(<TeamPage />)} />}
        </>
      )}
      <Route
        path="*"
        element={
          signedIn ? (
            inShell(home)
          ) : (
            <LoginPage product={product} />
          )
        }
      />
    </Routes>
  )
}
