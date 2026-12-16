import { useEffect, useState, lazy, Suspense } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Link,
  Navigate,
  NavLink,
  Route,
  Routes,
  useNavigate,
  useLocation,
} from "react-router-dom";
import {
  Building2,
  ChevronDown,
  CircleHelp,
  Layers3,
  LayoutDashboard,
  LogOut,
  ShieldCheck,
} from "lucide-react";
import { api, type Session, type Tenant } from "./api";
import { EmptyState, ErrorState, Loading, Status } from "./components";
import { EmployeeDirectory } from "./people/EmployeeDirectory";
import { EmployeeWizard } from "./people/EmployeeWizard";
import { EmployeeProfile } from "./people/EmployeeProfile";
import { OrganizationMasters } from "./people/OrganizationMasters";
import { RoleManagement } from "./access/RoleManagement";
import { MemberRoles } from "./access/MemberRoles";
import { PlatformTenants } from "./platform/PlatformTenants";
import { CompanyProfile } from "./admin/CompanyProfile";
import { AuditLog } from "./admin/AuditLog";
import { CompanySettings } from "./admin/CompanySettings";
import { CustomFields } from "./admin/CustomFields";
import { Documents } from "./admin/Documents";
import type { ReactNode } from "react";
import {
  SelfServiceDashboard,
  SelfServiceProfile,
  Notifications,
} from "./operations/SelfService";
import { SelfServicePolicies } from "./operations/SelfServicePolicies";
import { TimeConfiguration } from "./time/TimeConfiguration";
import {
  TimeAttendance,
  TimeSchedules,
  AttendanceDetail,
  AttendancePeriods,
} from "./time/TimeAttendance";
import { Approvals, ApprovalRoutes } from "./time/Approvals";
import { LeaveRequests, LeaveConfiguration } from "./time/Leave";
import { OvertimeRequests, OvertimeConfiguration } from "./time/Overtime";
import { TimeReports } from "./time/TimeReports";
import { LetterTemplates } from "./operations/LetterTemplates";
import {
  PayrollConfiguration,
  EmployeeSalaries,
} from "./payroll/PayrollConfiguration";
import { PayrollRuns } from "./payroll/PayrollRuns";
import { PayrollInputs, MySalary } from "./payroll/PayrollInputs";
import {
  OnboardingList,
  OnboardingDetails,
  OnboardingTemplates,
  AssignedOnboardingTasks,
} from "./operations/Onboarding";

const Recruitment = lazy(() => import("./recruitment/Recruitment"));

// The chosen company is remembered so that a page refresh does not silently move the person to another one.
// The tab's own choice wins (two tabs can show two companies); a new tab starts with the last one chosen.
// Only the company id is stored. It is a selection, not proof of access: an id the person cannot use is ignored.
const COMPANY_KEY = "hrerp.company";

function rememberedCompany(): string {
  try {
    return (
      window.sessionStorage.getItem(COMPANY_KEY) ??
      window.localStorage.getItem(COMPANY_KEY) ??
      ""
    );
  } catch {
    return ""; // storage is switched off in this browser
  }
}

function rememberCompany(storage: "sessionStorage" | "localStorage", id: string) {
  try {
    window[storage].setItem(COMPANY_KEY, id);
  } catch {
    // storage is switched off in this browser: the choice lasts until the page is reloaded
  }
}

export function App() {
  const session = useQuery({
    queryKey: ["session"],
    queryFn: () => api<Session>("/api/v1/auth/session"),
  });
  const [selected, setSelected] = useState(rememberedCompany);
  const [loggingOut, setLoggingOut] = useState(false);
  const [logoutError, setLogoutError] = useState<Error | null>(null);
  const cache = useQueryClient();
  const navigate = useNavigate();
  const location = useLocation();
  const employeeMode = location.pathname.startsWith("/self-service");
  const memberships = useQuery({
    queryKey: ["tenants"],
    queryFn: () => api<Tenant[]>("/api/v1/me/tenants"),
    enabled: session.data?.authenticated === true,
  });
  const platform = useQuery({
    queryKey: ["platform-me"],
    queryFn: () => api<{ platformAdmin: boolean }>("/api/v1/platform/me"),
    enabled: session.data?.authenticated === true,
  });
  const isPlatformAdmin = platform.data?.platformAdmin === true;
  const tenants = memberships.data ?? [];
  const tenant = tenants.find((t) => t.id === selected) ?? tenants[0];
  useEffect(() => {
    if (tenant) rememberCompany("sessionStorage", tenant.id);
  }, [tenant?.id]);
  const permissions = useQuery({
    queryKey: ["permissions", tenant?.id],
    queryFn: () =>
      api<string[]>(`/api/v1/tenant/${tenant!.id}/access/permissions`),
    enabled:
      session.data?.authenticated === true &&
      !!tenant &&
      ["ACTIVE", "TRIAL"].includes(tenant.status),
  });
  const allowed = new Set(permissions.data ?? []);
  const peopleProps = { tenantId: tenant?.id ?? "", permissions: allowed };
  function guard(permission: string, content: ReactNode) {
    if (permissions.isPending)
      return <Loading>Checking authorized access…</Loading>;
    if (permissions.error) return <ErrorState error={permissions.error} />;
    return allowed.has(permission) ? (
      content
    ) : (
      <EmptyState title="Access unavailable">
        Your assigned role does not permit this action.
      </EmptyState>
    );
  }
  async function logout() {
    if (!session.data) return;
    setLoggingOut(true);
    setLogoutError(null);
    try {
      const result = await api<{ redirectUrl?: string } | undefined>(
        "/api/v1/auth/logout",
        {
          method: "POST",
          headers: { [session.data.csrfHeader]: session.data.csrfToken },
        },
      );
      cache.clear();
      setSelected("");
      // The sign-in system must forget the person too, so the browser visits its sign-out address,
      // which sends it back here afterwards. Otherwise the next "Sign in" would be accepted silently.
      if (result?.redirectUrl) {
        window.location.assign(result.redirectUrl);
        return;
      }
      navigate("/");
      await session.refetch();
    } catch (error) {
      setLogoutError(error as Error);
    } finally {
      setLoggingOut(false);
    }
  }
  return (
    <div className="app">
      <aside className="sidebar">
        <Link className="brand" to="/">
          <div className="brand-icon">
            <Layers3 size={23} />
          </div>
          <span>
            HR ERP<small>Organization workspace</small>
          </span>
        </Link>
        <div className="workspace-label">WORKSPACE</div>
        <nav aria-label="Main navigation">
          {employeeMode ? (
            <>
              {allowed.has("ess.dashboard.view") && (
                <NavLink to="/self-service" end>
                  <LayoutDashboard size={19} />
                  My dashboard
                </NavLink>
              )}
              {allowed.has("ess.profile.view") && (
                <NavLink to="/self-service/profile">
                  <Building2 size={19} />
                  My profile
                </NavLink>
              )}
              {allowed.has("ess.document.view") && (
                <NavLink to="/self-service/documents">
                  <Layers3 size={19} />
                  Company documents
                </NavLink>
              )}
              {allowed.has("ess.payroll.salary.view") && (
                <NavLink to="/self-service/salary">
                  <Layers3 size={19} />
                  My salary
                </NavLink>
              )}
              {allowed.has("ess.overtime.view") && (
                <NavLink to="/self-service/overtime">
                  <Layers3 size={19} />
                  My overtime
                </NavLink>
              )}
              {allowed.has("ess.leave.view") && (
                <NavLink to="/self-service/leave">
                  <Layers3 size={19} />
                  My leave
                </NavLink>
              )}
              {allowed.has("ess.attendance.view") && (
                <>
                  <NavLink to="/self-service/attendance">
                    <Layers3 size={19} />
                    My attendance
                  </NavLink>
                  <NavLink to="/self-service/schedule">
                    <Layers3 size={19} />
                    My schedule
                  </NavLink>
                </>
              )}
              {allowed.has("ess.onboarding.view") && (
                <NavLink to="/self-service/onboarding">
                  <Layers3 size={19} />
                  My onboarding
                </NavLink>
              )}
              {allowed.has("notification.view") && (
                <NavLink to="/self-service/notifications">
                  <CircleHelp size={19} />
                  Notifications
                </NavLink>
              )}
              {(allowed.has("employee.profile.view") ||
                allowed.has("onboarding.view")) && (
                <NavLink to="/">
                  <LayoutDashboard size={19} />
                  HR workspace
                </NavLink>
              )}
            </>
          ) : (
            <>
              <NavLink to="/" end>
                <LayoutDashboard size={19} />
                Overview
              </NavLink>
              {isPlatformAdmin && (
                <NavLink to="/platform">
                  <ShieldCheck size={19} />
                  Companies (platform)
                </NavLink>
              )}
              {session.data?.authenticated && tenant && (
                <NavLink to="/organization">
                  <Building2 size={19} />
                  Organization profile
                </NavLink>
              )}
              {allowed.has("employee.profile.view") && (
                <NavLink to="/people/employees">
                  <Building2 size={19} />
                  Employees
                </NavLink>
              )}
              {(allowed.has("organization.view") ||
                allowed.has("employee.profile.view")) && (
                <NavLink to="/organization/masters">
                  <Layers3 size={19} />
                  Organization masters
                </NavLink>
              )}
              {allowed.has("overtime.view") && (
                <NavLink to="/time/overtime">
                  <Layers3 size={19} />
                  Overtime requests
                </NavLink>
              )}
              {allowed.has("recruitment.requisition.view") &&
                allowed.has("recruitment.job.view") &&
                allowed.has("recruitment.candidate.view") && (
                  <NavLink to="/recruitment" end>
                    <Layers3 size={19} />
                    Recruitment overview
                  </NavLink>
                )}
              {allowed.has("recruitment.requisition.view") && (
                <NavLink to="/recruitment/requisitions">
                  <Layers3 size={19} />
                  Manpower requests
                </NavLink>
              )}
              {allowed.has("recruitment.job.view") && (
                <NavLink to="/recruitment/jobs">
                  <Layers3 size={19} />
                  Job openings
                </NavLink>
              )}
              {allowed.has("recruitment.candidate.view") && (
                <>
                  <NavLink to="/recruitment/candidates">
                    <Layers3 size={19} />
                    Candidates
                  </NavLink>
                  <NavLink to="/recruitment/applications">
                    <Layers3 size={19} />
                    Recruitment pipeline
                  </NavLink>
                </>
              )}
              {allowed.has("recruitment.configuration.view") && (
                <NavLink to="/recruitment/configuration">
                  <Layers3 size={19} />
                  Recruitment configuration
                </NavLink>
              )}
              {(allowed.has("recruitment.interview.schedule") ||
                allowed.has("recruitment.interview.evaluate") ||
                allowed.has("recruitment.evaluation.view")) && (
                <NavLink to="/recruitment/interviews">
                  <Layers3 size={19} />
                  Interviews & evaluations
                </NavLink>
              )}
              {(allowed.has("recruitment.assessment.manage") ||
                allowed.has("recruitment.assessment.evaluate") ||
                allowed.has("recruitment.assessment.view")) && (
                <NavLink to="/recruitment/assessments">
                  <Layers3 size={19} />
                  Candidate assessments
                </NavLink>
              )}
              {allowed.has("recruitment.selection.view") && (
                <NavLink to="/recruitment/selections">
                  <Layers3 size={19} />
                  Candidate selections
                </NavLink>
              )}
              {allowed.has("payroll.configuration.view") && (
                <NavLink to="/payroll/configuration">
                  <Layers3 size={19} />
                  Payroll configuration
                </NavLink>
              )}
              {allowed.has("payroll.run.review") && (
                <NavLink to="/payroll/runs">
                  <Layers3 size={19} />
                  Payroll runs
                </NavLink>
              )}
              {allowed.has("payroll.input.manage") && (
                <NavLink to="/payroll/inputs">
                  <Layers3 size={19} />
                  Payroll inputs
                </NavLink>
              )}
              {allowed.has("payroll.salary.view") && (
                <NavLink to="/payroll/salaries">
                  <Layers3 size={19} />
                  Employee salaries
                </NavLink>
              )}
              {allowed.has("overtime.configuration.manage") && (
                <NavLink to="/configuration/overtime">
                  <ShieldCheck size={19} />
                  Overtime policies
                </NavLink>
              )}
              {(allowed.has("attendance.export") ||
                allowed.has("leave.export") ||
                allowed.has("overtime.export")) && (
                <NavLink to="/time/reports">
                  <Layers3 size={19} />
                  Time & leave reports
                </NavLink>
              )}
              {allowed.has("leave.view") && (
                <NavLink to="/leave">
                  <Layers3 size={19} />
                  Leave applications
                </NavLink>
              )}
              {allowed.has("leave.configuration.manage") && (
                <NavLink to="/configuration/leave">
                  <ShieldCheck size={19} />
                  Leave configuration
                </NavLink>
              )}
              {allowed.has("workflow.view") && (
                <NavLink to="/approvals">
                  <ShieldCheck size={19} />
                  Approval inbox
                </NavLink>
              )}
              {(allowed.has("document.view") ||
                allowed.has("document.manage")) && (
                <NavLink to="/documents">
                  <Layers3 size={19} />
                  Company documents
                </NavLink>
              )}
              {allowed.has("configuration.manage") && (
                <NavLink to="/administration/settings">
                  <Layers3 size={19} />
                  Company settings
                </NavLink>
              )}
              {allowed.has("configuration.manage") && (
                <NavLink to="/administration/custom-fields">
                  <Layers3 size={19} />
                  Custom fields
                </NavLink>
              )}
              {allowed.has("audit.view") && (
                <NavLink to="/administration/audit-log">
                  <Layers3 size={19} />
                  Audit log
                </NavLink>
              )}
              {allowed.has("access.view") && (
                <NavLink to="/access/roles">
                  <ShieldCheck size={19} />
                  Roles and permissions
                </NavLink>
              )}
              {allowed.has("access.view") && (
                <NavLink to="/access/users">
                  <ShieldCheck size={19} />
                  Users and roles
                </NavLink>
              )}
              {allowed.has("workflow.manage") && (
                <NavLink to="/configuration/approval-routes">
                  <ShieldCheck size={19} />
                  Approval routes
                </NavLink>
              )}
              {allowed.has("attendance.view") && (
                <NavLink to="/time/attendance">
                  <Layers3 size={19} />
                  Daily attendance
                </NavLink>
              )}
              {allowed.has("time.schedule.view") && (
                <NavLink to="/time/schedules">
                  <Layers3 size={19} />
                  Shift schedule
                </NavLink>
              )}
              {allowed.has("time.configuration.view") && (
                <NavLink to="/time/configuration">
                  <ShieldCheck size={19} />
                  Time configuration
                </NavLink>
              )}
              {allowed.has("recruitment.offer.view") && (
                <NavLink to="/recruitment/offers">
                  <Layers3 size={19} />
                  Job offers
                </NavLink>
              )}
              {allowed.has("hr.letter.template.view") && (
                <NavLink to="/operations/letter-templates">
                  <Layers3 size={19} />
                  Letter templates
                </NavLink>
              )}
              {allowed.has("onboarding.view") && (
                <NavLink to="/onboarding">
                  <Layers3 size={19} />
                  Onboarding
                </NavLink>
              )}
              {allowed.has("onboarding.task.update") && (
                <NavLink to="/onboarding/tasks">
                  <Layers3 size={19} />
                  Assigned onboarding tasks
                </NavLink>
              )}
              {allowed.has("configuration.manage") && (
                <NavLink to="/configuration/self-service">
                  <ShieldCheck size={19} />
                  Self-service settings
                </NavLink>
              )}
              {allowed.has("ess.dashboard.view") && (
                <NavLink to="/self-service">
                  <Building2 size={19} />
                  Employee portal
                </NavLink>
              )}
            </>
          )}
        </nav>
        <div className="sidebar-note">
          <ShieldCheck size={22} />
          <strong>Built around your organization</strong>
          <p>
            Secure access. Independent workspaces. One connected foundation.
          </p>
        </div>
        <div className="sidebar-footer">
          <span className="monogram">HR</span>
          <div>
            ERP foundation<small>Development workspace</small>
          </div>
        </div>
      </aside>
      <div className="main-area">
        <header className="header">
          <span className="breadcrumb">
            Workspace <span>/</span> Foundation
          </span>
          <div className="header-actions">
            {session.data?.authenticated && tenants.length > 0 && (
              <label className="tenant-select">
                <Building2 size={17} />
                <span className="sr-only">Select organization</span>
                <select
                  value={tenant?.id ?? ""}
                  onChange={(event) => {
                    setSelected(event.target.value);
                    rememberCompany("localStorage", event.target.value);
                    cache.removeQueries({ queryKey: ["profile"] });
                    if (employeeMode) navigate("/self-service");
                    else if (location.pathname.startsWith("/onboarding"))
                      navigate("/onboarding");
                    else if (location.pathname.startsWith("/people/"))
                      navigate("/people/employees");
                  }}
                >
                  {tenants.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
                <ChevronDown size={15} />
              </label>
            )}
            <a
              className="help"
              href="https://www.keycloak.org/docs/latest/server_admin/"
              target="_blank"
              rel="noreferrer"
              aria-label="Identity provider help"
            >
              <CircleHelp size={20} />
            </a>
            {session.data?.authenticated && (
              <button
                className="icon-button"
                aria-label="Sign out"
                disabled={loggingOut}
                onClick={logout}
              >
                <LogOut size={19} />
              </button>
            )}
          </div>
        </header>
        <main>
          {logoutError && <ErrorState error={logoutError} />}
          {session.isPending ? (
            <Loading />
          ) : session.error ? (
            <ErrorState error={session.error} retry={() => session.refetch()} />
          ) : !session.data.authenticated ? (
            <Welcome loginUrl={session.data.loginUrl} />
          ) : memberships.isPending ? (
            <Loading />
          ) : memberships.error ? (
            <ErrorState
              error={memberships.error}
              retry={() => memberships.refetch()}
            />
          ) : (
            <Routes key={tenant?.id}>
              <Route
                path="/recruitment/offers"
                element={guard(
                  "recruitment.offer.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="offers" />
                  </Suspense>,
                )}
              />
              <Route
                path="/operations/letter-templates"
                element={guard(
                  "hr.letter.template.view",
                  <LetterTemplates {...peopleProps} />,
                )}
              />
              <Route
                path="/recruitment/selections"
                element={guard(
                  "recruitment.selection.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="selections" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/assessments"
                element={guard(
                  allowed.has("recruitment.assessment.evaluate")
                    ? "recruitment.assessment.evaluate"
                    : allowed.has("recruitment.assessment.view")
                      ? "recruitment.assessment.view"
                      : "recruitment.assessment.manage",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="assessments" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/interviews"
                element={guard(
                  allowed.has("recruitment.interview.evaluate")
                    ? "recruitment.interview.evaluate"
                    : allowed.has("recruitment.evaluation.view")
                      ? "recruitment.evaluation.view"
                      : "recruitment.interview.schedule",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="interviews" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment"
                element={guard(
                  "recruitment.requisition.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="dashboard" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/configuration"
                element={guard(
                  "recruitment.configuration.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="configuration" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/requisitions"
                element={guard(
                  "recruitment.requisition.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="requisitions" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/jobs"
                element={guard(
                  "recruitment.job.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="jobs" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/candidates"
                element={guard(
                  "recruitment.candidate.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="candidates" />
                  </Suspense>,
                )}
              />
              <Route
                path="/recruitment/applications"
                element={guard(
                  "recruitment.candidate.view",
                  <Suspense fallback={<Loading />}>
                    <Recruitment {...peopleProps} mode="applications" />
                  </Suspense>,
                )}
              />
              <Route
                path="/time/overtime"
                element={guard(
                  "overtime.view",
                  <OvertimeRequests {...peopleProps} />,
                )}
              />
              <Route
                path="/payroll/configuration"
                element={guard(
                  "payroll.configuration.view",
                  <PayrollConfiguration {...peopleProps} />,
                )}
              />
              <Route
                path="/payroll/runs"
                element={guard(
                  "payroll.run.review",
                  <PayrollRuns {...peopleProps} />,
                )}
              />
              <Route
                path="/payroll/inputs"
                element={guard(
                  "payroll.input.manage",
                  <PayrollInputs {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/salary"
                element={guard(
                  "ess.payroll.salary.view",
                  <MySalary {...peopleProps} />,
                )}
              />
              <Route
                path="/payroll/salaries"
                element={guard(
                  "payroll.salary.view",
                  <EmployeeSalaries {...peopleProps} />,
                )}
              />
              <Route
                path="/configuration/overtime"
                element={guard(
                  "overtime.configuration.manage",
                  <OvertimeConfiguration {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/overtime"
                element={guard(
                  "ess.overtime.view",
                  <OvertimeRequests {...peopleProps} own />,
                )}
              />
              <Route
                path="/time/reports"
                element={<TimeReports {...peopleProps} />}
              />
              <Route
                path="/leave"
                element={guard(
                  "leave.view",
                  <LeaveRequests {...peopleProps} />,
                )}
              />
              <Route
                path="/configuration/leave"
                element={guard(
                  "leave.configuration.manage",
                  <LeaveConfiguration {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/leave"
                element={guard(
                  "ess.leave.view",
                  <LeaveRequests {...peopleProps} own />,
                )}
              />
              <Route
                path="/approvals"
                element={guard("workflow.view", <Approvals {...peopleProps} />)}
              />
              <Route
                path="/platform"
                element={
                  platform.isPending ? (
                    <Loading>Checking platform access…</Loading>
                  ) : isPlatformAdmin ? (
                    <PlatformTenants />
                  ) : (
                    <EmptyState title="Access unavailable">
                      This account is not a platform administrator.
                    </EmptyState>
                  )
                }
              />
              <Route
                path="/access/roles"
                element={guard("access.view", <RoleManagement {...peopleProps} />)}
              />
              <Route
                path="/access/users"
                element={guard("access.view", <MemberRoles {...peopleProps} />)}
              />
              <Route
                path="/configuration/approval-routes"
                element={guard(
                  "workflow.manage",
                  <ApprovalRoutes {...peopleProps} />,
                )}
              />
              <Route
                path="/time/configuration"
                element={guard(
                  "time.configuration.view",
                  <TimeConfiguration {...peopleProps} />,
                )}
              />
              <Route
                path="/time/schedules"
                element={guard(
                  "time.schedule.view",
                  <TimeSchedules {...peopleProps} />,
                )}
              />
              <Route
                path="/time/attendance"
                element={guard(
                  "attendance.view",
                  <TimeAttendance {...peopleProps} />,
                )}
              />
              <Route
                path="/time/attendance/:id"
                element={guard(
                  "attendance.view",
                  <AttendanceDetail {...peopleProps} />,
                )}
              />
              <Route
                path="/time/periods"
                element={guard(
                  "attendance.view",
                  <AttendancePeriods {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/attendance"
                element={guard(
                  "ess.attendance.view",
                  <TimeAttendance {...peopleProps} own />,
                )}
              />
              <Route
                path="/self-service/attendance/:id"
                element={guard(
                  "ess.attendance.view",
                  <AttendanceDetail {...peopleProps} own />,
                )}
              />
              <Route
                path="/self-service/schedule"
                element={guard(
                  "ess.attendance.view",
                  <TimeSchedules {...peopleProps} own />,
                )}
              />
              <Route
                path="/self-service"
                element={guard(
                  "ess.dashboard.view",
                  <SelfServiceDashboard {...peopleProps} />,
                )}
              />
              <Route
                path="/documents"
                element={guard(
                  allowed.has("document.manage")
                    ? "document.manage"
                    : "document.view",
                  <Documents {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/documents"
                element={guard(
                  "ess.document.view",
                  <Documents {...peopleProps} shared />,
                )}
              />
              <Route
                path="/administration/settings"
                element={guard(
                  "configuration.manage",
                  <CompanySettings {...peopleProps} />,
                )}
              />
              <Route
                path="/administration/custom-fields"
                element={guard(
                  "configuration.manage",
                  <CustomFields {...peopleProps} />,
                )}
              />
              <Route
                path="/administration/audit-log"
                element={guard("audit.view", <AuditLog {...peopleProps} />)}
              />
              <Route
                path="/self-service/profile"
                element={guard(
                  "ess.profile.view",
                  <SelfServiceProfile {...peopleProps} />,
                )}
              />
              <Route
                path="/self-service/onboarding"
                element={guard(
                  "ess.onboarding.view",
                  <OnboardingList {...peopleProps} own />,
                )}
              />
              <Route
                path="/self-service/onboarding/:id"
                element={guard(
                  "ess.onboarding.view",
                  <OnboardingDetails {...peopleProps} own />,
                )}
              />
              <Route
                path="/self-service/notifications"
                element={guard(
                  "notification.view",
                  <Notifications {...peopleProps} />,
                )}
              />
              <Route
                path="/configuration/self-service"
                element={guard(
                  "configuration.manage",
                  <SelfServicePolicies {...peopleProps} />,
                )}
              />
              <Route
                path="/onboarding"
                element={guard(
                  "onboarding.view",
                  <OnboardingList {...peopleProps} />,
                )}
              />
              <Route
                path="/onboarding/templates"
                element={guard(
                  "onboarding.template.manage",
                  <OnboardingTemplates {...peopleProps} />,
                )}
              />
              <Route
                path="/onboarding/tasks"
                element={guard(
                  "onboarding.task.update",
                  <AssignedOnboardingTasks {...peopleProps} />,
                )}
              />
              <Route
                path="/onboarding/:id"
                element={guard(
                  "onboarding.view",
                  <OnboardingDetails {...peopleProps} />,
                )}
              />
              <Route
                path="/people/employees"
                element={guard(
                  "employee.profile.view",
                  <EmployeeDirectory {...peopleProps} />,
                )}
              />
              <Route
                path="/people/employees/new"
                element={guard(
                  "employee.profile.create",
                  <EmployeeWizard {...peopleProps} />,
                )}
              />
              <Route
                path="/people/employees/:id"
                element={guard(
                  "employee.profile.view",
                  <EmployeeProfile {...peopleProps} />,
                )}
              />
              <Route
                path="/organization/masters"
                element={guard(
                  allowed.has("organization.view")
                    ? "organization.view"
                    : "employee.profile.view",
                  <OrganizationMasters {...peopleProps} />,
                )}
              />
              <Route
                path="/"
                element={
                  allowed.has("ess.dashboard.view") &&
                  !allowed.has("employee.profile.view") &&
                  !allowed.has("onboarding.view") ? (
                    <Navigate to="/self-service" replace />
                  ) : isPlatformAdmin && !memberships.isPending && !tenants.length ? (
                    // A platform administrator belongs to no company, so the company list is their home.
                    <Navigate to="/platform" replace />
                  ) : (
                    <Overview tenants={tenants} tenant={tenant} />
                  )
                }
              />
              <Route
                path="/organization"
                element={
                  tenant ? (
                    <CompanyProfile tenant={tenant} permissions={allowed} />
                  ) : (
                    <Navigate to="/" replace />
                  )
                }
              />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          )}
        </main>
        <footer className="page-footer">
          HR Management ERP <span>Secure workspace foundation</span>
        </footer>
      </div>
    </div>
  );
}

function Welcome({ loginUrl }: { loginUrl: string }) {
  return (
    <>
      <div className="eyebrow">YOUR PEOPLE. YOUR ORGANIZATION.</div>
      <h1>
        A strong foundation
        <br />
        for everything ahead.
      </h1>
      <p className="intro">
        One secure place to connect your organization, its people, and the way
        you work.
      </p>
      <section className="welcome-panel">
        <div>
          <span className="section-kicker">WELCOME TO HR ERP</span>
          <h2>Your workspace starts here.</h2>
          <p>
            Sign in with your organization account to view your authorized
            workspaces.
          </p>
          <a className="primary button" href={loginUrl}>
            Sign in securely
          </a>
          <div className="secure-note">
            <ShieldCheck size={16} />
            Protected by your identity provider
          </div>
        </div>
        <div className="architecture" aria-hidden="true">
          <div className="arch-top">
            <Building2 size={24} />
            Your organization
          </div>
          <div className="arch-line" />
          <div className="arch-row">
            <span>Structure</span>
            <span>Access</span>
            <span>Configuration</span>
          </div>
        </div>
      </section>
      <div className="feature-grid">
        <article>
          <Building2 />
          <h3>Independent workspaces</h3>
          <p>
            Each company has its own organization and authorized memberships.
          </p>
        </article>
        <article>
          <ShieldCheck />
          <h3>Security at the core</h3>
          <p>
            Verified identities and database isolation protect organization
            data.
          </p>
        </article>
        <article>
          <Layers3 />
          <h3>Ready to grow</h3>
          <p>A modular foundation for future HR capabilities.</p>
        </article>
      </div>
      <div className="development-note">
        Employee Management core is available to authorized HR users. Documents,
        invitations, custom fields and imports remain under development.
      </div>
    </>
  );
}

function Overview({ tenants, tenant }: { tenants: Tenant[]; tenant?: Tenant }) {
  const health = useQuery({
    queryKey: ["health"],
    queryFn: () => api<{ status: string }>("/actuator/health"),
    refetchInterval: 60_000,
  });
  return (
    <>
      <div className="eyebrow">WORKSPACE OVERVIEW</div>
      <h1>Your organization, connected.</h1>
      <p className="intro">
        Manage your workspace foundation with a clear view of your authorized
        access.
      </p>
      <div className="metric-grid">
        <article className="metric">
          <Building2 size={21} />
          <span>Authorized workspaces</span>
          <strong>{tenants.length}</strong>
          <small>From your active memberships</small>
        </article>
        <article className="metric">
          <ShieldCheck size={21} />
          <span>Selected workspace</span>
          <strong className="text-metric">
            {tenant?.code ?? "None assigned"}
          </strong>
          <small>
            {tenant?.scope.toLowerCase().replaceAll("_", " ") ??
              "Contact your administrator"}
          </small>
        </article>
        <article className="metric">
          <Layers3 size={21} />
          <span>Application health</span>
          <strong className="text-metric">
            {health.isPending
              ? "Checking…"
              : health.error
                ? "Unavailable"
                : health.data.status}
          </strong>
          <small>Live backend health check</small>
        </article>
      </div>
      <section className="panel">
        <div className="panel-heading">
          <div>
            <h2>Your workspaces</h2>
            <p>Only organizations you’re authorized to access appear here.</p>
          </div>
          <span className="count">{tenants.length} total</span>
        </div>
        {!tenants.length ? (
          <EmptyState title="No workspaces assigned">
            Ask your platform administrator to activate your membership.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Organization</th>
                  <th>Code</th>
                  <th>Deployment</th>
                  <th>Access scope</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {tenants.map((t) => (
                  <tr key={t.id}>
                    <td>
                      <strong>{t.name}</strong>
                    </td>
                    <td>{t.code}</td>
                    <td>{t.deploymentType.toLowerCase()}</td>
                    <td>{t.scope.toLowerCase().replaceAll("_", " ")}</td>
                    <td>
                      <Status value={t.status} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <div className="development-note">
        Authorized HR users can manage core employee records and organization
        masters. Additional administration and shared services remain in
        development.
      </div>
    </>
  );
}

