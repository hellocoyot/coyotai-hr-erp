import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Definition } from "./PayrollConfiguration";
import type { Route } from "../time/Approvals";

type Input = {
  id: string;
  display_name: string;
  period_name: string;
  component_name: string;
  amount: number;
  reason: string;
  status: string;
  consumed_run_id: string | null;
};
const endpoint = (tenant: string) => `${base(tenant)}/payroll`;
export function PayrollInputs({ tenantId, permissions }: PeopleProps) {
  const [creating, setCreating] = useState(false),
    [key, setKey] = useState(() => crypto.randomUUID());
  const list = useQuery({
    queryKey: ["payroll-inputs", tenantId],
    queryFn: () => api<Input[]>(`${endpoint(tenantId)}/inputs`),
  });
  const definitions = useQuery({
    queryKey: ["payroll-definitions", tenantId],
    queryFn: () => api<Definition[]>(`${endpoint(tenantId)}/definitions`),
    enabled: creating,
  });
  const periods = useQuery({
    queryKey: ["payroll-periods", tenantId],
    queryFn: () =>
      api<{ id: string; name: string }[]>(`${endpoint(tenantId)}/periods`),
    enabled: creating,
  });
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
    enabled: creating,
  });
  const [search, setSearch] = useState("");
  const employees = useQuery({
    queryKey: ["payroll-input-employees", tenantId, search],
    queryFn: () =>
      api<{
        items: { id: string; displayName: string; employeeCode: string }[];
        total: number;
      }>(
        `${base(tenantId)}/employees?size=100&search=${encodeURIComponent(search)}`,
      ),
    enabled: creating,
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/inputs`, {
        requestKey: key,
        periodId: f.get("period"),
        employeeId: f.get("employee"),
        componentVersionId: f.get("component"),
        amount: f.get("amount"),
        reason: f.get("reason"),
        approvalRouteVersionId: f.get("route"),
      }),
    onSuccess: () => {
      setCreating(false);
      setKey(crypto.randomUUID());
      void list.refetch();
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">AUTHORIZED PAYROLL ADJUSTMENTS</div>
          <h1>Payroll inputs</h1>
          <p className="intro">
            One-time earnings and deductions require independent approval before
            calculation.
          </p>
        </div>
        {permissions.has("payroll.input.manage") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Create payroll input
          </button>
        )}
      </div>
      {creating && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate(new FormData(e.currentTarget));
          }}
        >
          <div className="form-grid">
            <Field label="Search employee">
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </Field>
            <Field label="Employee *">
              <select name="employee" required>
                <option value="">Choose employee</option>
                {employees.data?.items.map((e) => (
                  <option key={e.id} value={e.id}>
                    {e.displayName} · {e.employeeCode}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Payroll period *">
              <select required name="period">
                <option value="">Choose period</option>
                {periods.data?.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Manual component *">
              <select required name="component">
                <option value="">Choose component</option>
                {definitions.data
                  ?.filter(
                    (d) =>
                      d.kind === "COMPONENT" &&
                      d.status === "ACTIVE" &&
                      d.configuration.component?.method === "MANUAL",
                  )
                  .map((d) => (
                    <option key={d.versionId} value={d.versionId}>
                      {d.name} v{d.version} · {d.configuration.component!.type}
                    </option>
                  ))}
              </select>
            </Field>
            <Field label="Amount *">
              <input
                name="amount"
                type="number"
                required
                min="0.0001"
                max="999999999999"
                step="0.0001"
              />
            </Field>
            <Field label="Approval route *">
              <select name="route" required>
                <option value="">Choose payroll input route</option>
                {routes.data
                  ?.filter((r) => r.domain === "PAYROLL_INPUT")
                  .map((r) => (
                    <option key={r.versionId} value={r.versionId}>
                      {r.name} v{r.version}
                    </option>
                  ))}
              </select>
            </Field>
            <Field label="Reason *">
              <textarea name="reason" required maxLength={1000} />
            </Field>
          </div>
          {employees.data && employees.data.total > 100 && (
            <p>Showing the first 100 matches; narrow the employee search.</p>
          )}
          {[
            employees.error,
            definitions.error,
            periods.error,
            routes.error,
            save.error,
          ].map((error, i) => error && <ErrorState key={i} error={error} />)}
          <button className="primary" disabled={save.isPending}>
            Submit input for approval
          </button>
        </form>
      )}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.length ? (
        <EmptyState title="No payroll inputs">
          Only approved manual components in the employee's salary structure can
          enter payroll.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Period / component</th>
                  <th>Amount</th>
                  <th>Status</th>
                  <th>Reason</th>
                </tr>
              </thead>
              <tbody>
                {list.data.map((i) => (
                  <tr key={i.id}>
                    <td>{i.display_name}</td>
                    <td>
                      {i.period_name}
                      <small>{i.component_name}</small>
                    </td>
                    <td>{i.amount.toFixed(2)}</td>
                    <td>
                      <Status value={i.status} />
                      {i.consumed_run_id && (
                        <small>Included in finalized payroll</small>
                      )}
                    </td>
                    <td>{i.reason}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  );
}
type Salary = {
  assignmentId: string;
  fromDate: string;
  toDate: string;
  summary: {
    structureName: string;
    currency: string;
    monthlyEarnings: number;
    monthlyDeductions: number;
    components: { code: string; name: string; type: string; amount: number }[];
  };
};
export function MySalary({ tenantId }: PeopleProps) {
  const list = useQuery({
    queryKey: ["my-salary", tenantId],
    queryFn: () => api<Salary[]>(`${base(tenantId)}/me/salary`),
  });
  return (
    <>
      <div className="eyebrow">EMPLOYEE SELF-SERVICE</div>
      <h1>My salary</h1>
      <p className="intro">
        Approved contractual monthly earnings and deductions before attendance,
        statutory and period adjustments. Released payslips show actual payroll
        amounts.
      </p>
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.length ? (
        <EmptyState title="No approved salary assignments">
          Your HR team has not published an approved salary assignment for your
          account.
        </EmptyState>
      ) : (
        list.data.map((s) => (
          <section className="panel" key={s.assignmentId}>
            <h2>{s.summary.structureName}</h2>
            <p>
              {formatDate(s.fromDate)} — {formatDate(s.toDate)} ·{" "}
              {s.summary.currency}
            </p>
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>Component</th>
                    <th>Type</th>
                    <th>Monthly amount</th>
                  </tr>
                </thead>
                <tbody>
                  {s.summary.components.map((c) => (
                    <tr key={c.code}>
                      <td>{c.name}</td>
                      <td>{c.type}</td>
                      <td>{c.amount.toFixed(2)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p>
              Monthly earnings {s.summary.monthlyEarnings.toFixed(2)} ·
              Scheduled deductions {s.summary.monthlyDeductions.toFixed(2)}
            </p>
          </section>
        ))
      )}
    </>
  );
}
