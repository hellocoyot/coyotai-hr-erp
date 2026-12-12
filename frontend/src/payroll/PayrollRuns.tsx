import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import { Result, type SalaryResult } from "./PayrollConfiguration";

type Run = {
  id: string;
  periodId: string;
  periodName: string;
  status: string;
  currentRevision: number;
  version: number;
  finalizedAt: string | null;
};
type Period = { id: string; name: string; fromDate: string; toDate: string };
export type RunDetail = {
  run: Run;
  revisionId: string | null;
  workflowId: string | null;
  snapshot: null | {
    engineVersion: string;
    period: Period;
    group: { name: string; configuration: { group: { currency: string } } };
    gross: number;
    deductions: number;
    net: number;
    employerCost: number;
    employees: {
      employeeId: string;
      name: string;
      employeeCode: string;
      eligibleDays: number;
      payableDays: number;
      unpaidDays: number;
      calculation: SalaryResult;
    }[];
    exceptions: {
      severity: string;
      employeeId: string | null;
      workDate: string | null;
      code: string;
      message: string;
    }[];
  };
};
const endpoint = (tenant: string) => `${base(tenant)}/payroll`;
const money = (n: number, currency: string) =>
  new Intl.NumberFormat(undefined, { style: "currency", currency }).format(n);
export function PayrollRuns({ tenantId, permissions }: PeopleProps) {
  const cache = useQueryClient();
  const [selected, setSelected] = useState<string>(),
    [creating, setCreating] = useState(false),
    [reason, setReason] = useState(""),
    [confirmed, setConfirmed] = useState(false),
    [employee, setEmployee] = useState<string>();
  const [requestKey, setRequestKey] = useState(() => crypto.randomUUID());
  const runs = useQuery({
    queryKey: ["payroll-runs", tenantId],
    queryFn: () => api<Run[]>(`${endpoint(tenantId)}/runs`),
  });
  const detail = useQuery({
    queryKey: ["payroll-run", tenantId, selected],
    queryFn: () => api<RunDetail>(`${endpoint(tenantId)}/runs/${selected}`),
    enabled: !!selected,
  });
  const periods = useQuery({
    queryKey: ["payroll-periods", tenantId],
    queryFn: () => api<Period[]>(`${endpoint(tenantId)}/periods`),
    enabled: creating,
  });
  const create = useMutation({
    mutationFn: (periodId: string) =>
      writeApi<Run>(`${endpoint(tenantId)}/runs`, { requestKey, periodId }),
    onSuccess: (r) => {
      setSelected(r.id);
      setCreating(false);
      setRequestKey(crypto.randomUUID());
      void runs.refetch();
    },
  });
  const action = useMutation({
    mutationFn: (name: string) =>
      writeApi<RunDetail>(`${endpoint(tenantId)}/runs/${selected}/${name}`, {
        version: detail.data!.run.version,
        reason,
      }),
    onSuccess: (r) => {
      cache.setQueryData(["payroll-run", tenantId, selected], r);
      void runs.refetch();
      setReason("");
      setConfirmed(false);
    },
  });
  const r = detail.data,
    snapshot = r?.snapshot,
    currency = snapshot?.group.configuration.group.currency ?? "INR";
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">PAYROLL PROCESSING</div>
          <h1>Payroll runs</h1>
          <p className="intro">
            Review dated salaries and finalized attendance before independent
            approval.
          </p>
        </div>
        {permissions.has("payroll.run.create") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Prepare payroll
          </button>
        )}
      </div>
      {creating && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            create.mutate(String(new FormData(e.currentTarget).get("period")));
          }}
        >
          <h2>Prepare monthly payroll</h2>
          <Field label="Payroll period *">
            <select name="period" required>
              <option value="">Choose period</option>
              {periods.data?.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name} · {formatDate(p.fromDate)} — {formatDate(p.toDate)}
                </option>
              ))}
            </select>
          </Field>
          {periods.error && <ErrorState error={periods.error} />}
          {create.error && <ErrorState error={create.error} />}
          <button className="primary" disabled={create.isPending}>
            Create draft run
          </button>
        </form>
      )}
      {runs.isPending ? (
        <Loading />
      ) : runs.error ? (
        <ErrorState error={runs.error} />
      ) : !runs.data.length ? (
        <EmptyState title="No payroll runs">
          Configure a payroll group and monthly period before preparing payroll.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Period</th>
                  <th>Status</th>
                  <th>Calculation</th>
                  <th>Review</th>
                </tr>
              </thead>
              <tbody>
                {runs.data.map((run) => (
                  <tr key={run.id}>
                    <td>{run.periodName}</td>
                    <td>
                      <Status value={run.status} />
                    </td>
                    <td>Revision {run.currentRevision}</td>
                    <td>
                      <button
                        className="secondary"
                        onClick={() => {
                          setSelected(run.id);
                          setEmployee(undefined);
                          setReason("");
                          setConfirmed(false);
                        }}
                      >
                        Review run
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
      {selected &&
        (detail.isPending ? (
          <Loading />
        ) : detail.error ? (
          <ErrorState error={detail.error} />
        ) : (
          r && (
            <>
              <section className="panel">
                <div className="panel-heading">
                  <h2>
                    {r.run.periodName} · <Status value={r.run.status} />
                  </h2>
                  <button
                    className="text-button"
                    onClick={() => setSelected(undefined)}
                  >
                    Close run
                  </button>
                </div>
                {snapshot && (
                  <>
                    <p>
                      {snapshot.group.name} ·{" "}
                      {formatDate(snapshot.period.fromDate)} —{" "}
                      {formatDate(snapshot.period.toDate)}
                    </p>
                    <div className="metric-grid">
                      {[
                        ["Gross earnings", snapshot.gross],
                        ["Deductions", snapshot.deductions],
                        ["Net pay", snapshot.net],
                        ["Employer cost", snapshot.employerCost],
                      ].map(([title, amount]) => (
                        <article className="metric" key={String(title)}>
                          <span>{title}</span>
                          <strong>{money(Number(amount), currency)}</strong>
                        </article>
                      ))}
                    </div>
                  </>
                )}
                {r.run.status !== "FINALIZED" && (
                  <div>
                    <Field label="Processing / review reason *">
                      <textarea
                        maxLength={1000}
                        required
                        value={reason}
                        onChange={(e) => setReason(e.target.value)}
                      />
                    </Field>
                    <div className="button-row">
                      {permissions.has("payroll.run.calculate") &&
                        r.run.status !== "PENDING" && (
                          <button
                            className="secondary"
                            disabled={!reason.trim() || action.isPending}
                            onClick={() => action.mutate("calculate")}
                          >
                            Calculate & validate
                          </button>
                        )}
                      {permissions.has("payroll.run.create") &&
                        r.run.status === "CALCULATED" && (
                          <button
                            className="primary"
                            disabled={
                              !reason.trim() ||
                              action.isPending ||
                              !!snapshot?.exceptions.length
                            }
                            onClick={() => action.mutate("submit")}
                          >
                            Submit for approval
                          </button>
                        )}
                      {permissions.has("payroll.run.finalize") &&
                        r.run.status === "APPROVED" && (
                          <>
                            <label>
                              <input
                                type="checkbox"
                                checked={confirmed}
                                onChange={(e) => setConfirmed(e.target.checked)}
                              />{" "}
                              I reviewed this revision and its totals
                            </label>
                            <button
                              className="primary"
                              disabled={
                                !reason.trim() || !confirmed || action.isPending
                              }
                              onClick={() => action.mutate("finalize")}
                            >
                              Finalize payroll
                            </button>
                          </>
                        )}
                      {r.run.status === "PENDING" && (
                        <Link to="/approvals">Open assigned approvals</Link>
                      )}
                    </div>
                    {action.error && <ErrorState error={action.error} />}
                  </div>
                )}
              </section>
              {snapshot && (
                <>
                  <section className="panel">
                    <h2>Validation exceptions</h2>
                    {!snapshot.exceptions.length ? (
                      <p>No calculation blockers.</p>
                    ) : (
                      <div className="table-scroll">
                        <table>
                          <thead>
                            <tr>
                              <th>Severity</th>
                              <th>Employee / date</th>
                              <th>Explanation</th>
                            </tr>
                          </thead>
                          <tbody>
                            {snapshot.exceptions.map((ex, i) => (
                              <tr key={i}>
                                <td>
                                  <Status value={ex.severity} />
                                </td>
                                <td>
                                  {snapshot.employees.find(
                                    (e) => e.employeeId === ex.employeeId,
                                  )?.name ?? "Payroll group"}
                                  {ex.workDate && (
                                    <small>{formatDate(ex.workDate)}</small>
                                  )}
                                </td>
                                <td>
                                  {ex.message}
                                  <small>{ex.code.replaceAll("_", " ")}</small>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}
                  </section>
                  <section className="panel">
                    <h2>Employee calculations</h2>
                    <div className="table-scroll">
                      <table>
                        <thead>
                          <tr>
                            <th>Employee</th>
                            <th>Eligible / payable days</th>
                            <th>Unpaid days</th>
                            <th>Gross</th>
                            <th>Deductions</th>
                            <th>Net pay</th>
                            <th>Details</th>
                          </tr>
                        </thead>
                        <tbody>
                          {snapshot.employees.map((e) => (
                            <tr key={e.employeeId}>
                              <td>
                                {e.name}
                                <small>{e.employeeCode}</small>
                              </td>
                              <td>
                                {e.eligibleDays} / {e.payableDays}
                              </td>
                              <td>{e.unpaidDays}</td>
                              <td>{money(e.calculation.gross, currency)}</td>
                              <td>
                                {money(e.calculation.deductions, currency)}
                              </td>
                              <td>{money(e.calculation.net, currency)}</td>
                              <td>
                                <button
                                  className="text-button"
                                  onClick={() => setEmployee(e.employeeId)}
                                >
                                  View components
                                </button>
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </section>
                  {employee &&
                    snapshot.employees.find(
                      (e) => e.employeeId === employee,
                    ) && (
                      <Result
                        result={
                          snapshot.employees.find(
                            (e) => e.employeeId === employee,
                          )!.calculation
                        }
                      />
                    )}
                </>
              )}
            </>
          )
        ))}
    </>
  );
}
