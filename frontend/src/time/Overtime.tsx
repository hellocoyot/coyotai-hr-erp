import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate, useMasters } from "../people/api";
import type { Page, PeopleProps } from "../people/types";
import type { Route } from "./Approvals";
import type { Schedule } from "./types";
import { localDate } from "./TimeConfiguration";

type Rules = {
  minimumMinutes: number;
  maximumMinutes: number;
  roundingMinutes: number;
  approvalRouteVersionId: string;
  compOffAllowed: boolean;
  compOffLeavePolicyVersionId: string | null;
  minutesPerCompOffDay: number;
  branchId: string | null;
  employeeCategoryId: string | null;
};
type Policy = {
  id: string;
  code: string;
  name: string;
  versionId: string;
  version: number;
  effectiveFrom: string;
  rules: Rules;
  status: string;
};
type Request = {
  id: string;
  employeeName: string;
  workDate: string;
  requestedMinutes: number;
  compensation: string;
  reason: string;
  status: string;
  approvedMinutes: number | null;
  compOffDays: number | null;
};
export function OvertimeRequests({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const [creating, setCreating] = useState(false);
  const q = useQuery({
    queryKey: ["overtime-requests", tenantId, own],
    queryFn: () =>
      api<Request[]>(`${base(tenantId)}/${own ? "me/" : ""}overtime-requests`),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            {own ? "EMPLOYEE SELF-SERVICE" : "TIME & ATTENDANCE"}
          </div>
          <h1>Overtime & comp-off</h1>
          <p className="intro">
            Request recognition of finalized eligible work. Compensation
            approvals retain their source attendance revision.
          </p>
        </div>
        {own && permissions.has("ess.overtime.apply") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Request overtime
          </button>
        )}
      </div>
      {creating && (
        <RequestForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void q.refetch();
          }}
        />
      )}
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.length ? (
          <EmptyState title="No overtime requests">
            Eligible completed work can be requested after HR finalizes
            attendance.
          </EmptyState>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Work date</th>
                  <th>Requested</th>
                  <th>Compensation</th>
                  <th>Approved</th>
                  <th>Status</th>
                  <th>Reason</th>
                </tr>
              </thead>
              <tbody>
                {q.data.map((r) => (
                  <tr key={r.id}>
                    <td>{r.employeeName}</td>
                    <td>{formatDate(r.workDate)}</td>
                    <td>{r.requestedMinutes} min</td>
                    <td>
                      {r.compensation === "COMP_OFF"
                        ? "Compensatory leave"
                        : "Overtime record"}
                    </td>
                    <td>
                      {r.approvedMinutes == null
                        ? "—"
                        : `${r.approvedMinutes} min`}
                      {r.compOffDays != null && (
                        <small>{r.compOffDays} days credited</small>
                      )}
                    </td>
                    <td>
                      <Status value={r.status} />
                    </td>
                    <td>{r.reason}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <p className="form-hint">
        Salary calculation, prior-work authorization, credit expiry and overtime
        cancellation are not implemented in this increment.
      </p>
    </>
  );
}
function RequestForm({
  tenantId,
  done,
}: {
  tenantId: string;
  done: () => void;
}) {
  const [schedule, setSchedule] = useState(""),
    [policy, setPolicy] = useState(""),
    [minutes, setMinutes] = useState(60),
    [mode, setMode] = useState("OVERTIME"),
    [reason, setReason] = useState("");
  const [key] = useState(() => crypto.randomUUID());
  const from = new Date(Date.now() - 89 * 86400000).toLocaleDateString("en-CA");
  const schedules = useQuery({
    queryKey: ["overtime-schedules", tenantId, from],
    queryFn: () =>
      api<Page<Schedule>>(
        `${base(tenantId)}/me/overtime-schedules?from=${from}&to=${localDate()}&size=100`,
      ),
  });
  const policies = useQuery({
    queryKey: ["overtime-policies", tenantId, true],
    queryFn: () => api<Policy[]>(`${base(tenantId)}/me/overtime-policies`),
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/me/overtime-requests`, {
        requestKey: key,
        scheduleId: schedule,
        policyVersionId: policy,
        requestedMinutes: minutes,
        compensation: mode,
        reason,
      }),
    onSuccess: done,
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>Request completed overtime</h2>
      <div className="form-grid">
        <Field label="Qualifying schedule *">
          <select
            required
            value={schedule}
            onChange={(e) => setSchedule(e.target.value)}
          >
            <option value="">Choose work date</option>
            {schedules.data?.items.map((s) => (
              <option key={s.id} value={s.id}>
                {formatDate(s.workDate)} · {s.shiftName} · {s.dayType}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Policy *">
          <select
            required
            value={policy}
            onChange={(e) => {
              setPolicy(e.target.value);
              setMode("OVERTIME");
            }}
          >
            <option value="">Choose overtime policy</option>
            {policies.data?.map((p) => (
              <option key={p.versionId} value={p.versionId}>
                {p.name} · v{p.version}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Requested minutes *">
          <input
            required
            type="number"
            min={1}
            max={1440}
            value={minutes}
            onChange={(e) => setMinutes(Number(e.target.value))}
          />
        </Field>
        <Field label="Compensation">
          <select value={mode} onChange={(e) => setMode(e.target.value)}>
            <option value="OVERTIME">Approved overtime record</option>
            {policies.data?.find((p) => p.versionId === policy)?.rules
              .compOffAllowed && (
              <option value="COMP_OFF">Compensatory leave credit</option>
            )}
          </select>
        </Field>
        <Field label="Reason *">
          <textarea
            required
            maxLength={1000}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </Field>
      </div>
      {schedules.error && <ErrorState error={schedules.error} />}{" "}
      {policies.error && <ErrorState error={policies.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Submit for approval
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
      <p className="form-hint">
        Showing up to 100 assigned schedules from the last 90 days. The server
        checks finalization, actual eligible minutes, policy applicability and
        previous compensation.
      </p>
    </form>
  );
}
export function OvertimeConfiguration({ tenantId }: PeopleProps) {
  const activation = useMutation({
    mutationFn: (p: Policy) =>
      writeApi(
        `${base(tenantId)}/overtime-policies/${p.id}/status`,
        {
          status: p.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
          expectedVersion: p.version,
        },
        "PATCH",
      ),
    onSuccess: () => q.refetch(),
  });
  const [editing, setEditing] = useState<Policy | null | undefined>();
  const q = useQuery({
    queryKey: ["overtime-policies", tenantId, false],
    queryFn: () => api<Policy[]>(`${base(tenantId)}/overtime-policies`),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">TIME CONFIGURATION</div>
          <h1>Overtime policies</h1>
          <p className="intro">
            Set eligible minutes, rounding, approval and compensatory-leave
            conversion.
          </p>
        </div>
        <button className="primary" onClick={() => setEditing(null)}>
          Create policy
        </button>
      </div>
      {editing !== undefined && (
        <PolicyForm
          key={editing?.id ?? "new"}
          tenantId={tenantId}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void q.refetch();
          }}
        />
      )}
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.length ? (
          <EmptyState title="No overtime policies">
            Create a policy and approval route before accepting requests.
          </EmptyState>
        ) : (
          q.data.map((p) => (
            <article className="period-row" key={p.id}>
              <div>
                <h3>
                  {p.name} · v{p.version}
                </h3>
                <p>
                  {p.rules.minimumMinutes}–{p.rules.maximumMinutes} minutes ·
                  Round down to {p.rules.roundingMinutes} minutes
                </p>
                <p>
                  {p.rules.compOffAllowed
                    ? `${p.rules.minutesPerCompOffDay} approved minutes per compensatory-leave day`
                    : "Overtime records only"}
                </p>
              </div>
              <div className="button-row">
                <Status value={p.status} />
                <button className="secondary" onClick={() => setEditing(p)}>
                  Publish revision
                </button>
                <button
                  className="text-button"
                  disabled={activation.isPending}
                  onClick={() => activation.mutate(p)}
                >
                  {p.status === "ACTIVE" ? "Deactivate" : "Reactivate"}
                </button>
              </div>
            </article>
          ))
        )}
      </section>
      {activation.error && <ErrorState error={activation.error} />}
    </>
  );
}
function PolicyForm({
  tenantId,
  prior,
  done,
}: {
  tenantId: string;
  prior: Policy | null;
  done: () => void;
}) {
  const [code, setCode] = useState(prior?.code ?? ""),
    [name, setName] = useState(prior?.name ?? ""),
    [effective, setEffective] = useState(prior?.effectiveFrom ?? localDate());
  const [rules, setRules] = useState<Rules>(
    prior?.rules ?? {
      minimumMinutes: 30,
      maximumMinutes: 240,
      roundingMinutes: 15,
      approvalRouteVersionId: "",
      compOffAllowed: false,
      compOffLeavePolicyVersionId: null,
      minutesPerCompOffDay: 480,
      branchId: null,
      employeeCategoryId: null,
    },
  );
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
  });
  const leaves = useQuery({
    queryKey: ["leave-policies", tenantId],
    queryFn: () =>
      api<{ id: string; name: string; versionId: string; version: number }[]>(
        `${base(tenantId)}/leave-policies`,
      ),
    enabled: rules.compOffAllowed,
  });
  const masters = useMasters(tenantId);
  const save = useMutation({
    mutationFn: () =>
      writeApi(
        `${base(tenantId)}/overtime-policies${prior ? `/${prior.id}/versions` : ""}`,
        {
          code,
          name,
          effectiveFrom: effective,
          expectedVersion: prior?.version ?? 0,
          rules,
        },
      ),
    onSuccess: done,
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>{prior ? "Publish overtime revision" : "Create overtime policy"}</h2>
      <div className="form-grid">
        <Field label="Code *">
          <input
            required
            disabled={!!prior}
            maxLength={40}
            pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
          />
        </Field>
        <Field label="Name *">
          <input
            required
            maxLength={200}
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </Field>
        <Field label="Effective from *">
          <input
            required
            type="date"
            value={effective}
            onChange={(e) => setEffective(e.target.value)}
          />
        </Field>
        {(
          [
            ["minimumMinutes", "Minimum eligible minutes"],
            ["maximumMinutes", "Maximum approved minutes"],
            ["roundingMinutes", "Round down to minutes"],
          ] as const
        ).map(([key, label]) => (
          <Field key={key} label={label}>
            <input
              type="number"
              min={1}
              max={key === "roundingMinutes" ? 120 : 1440}
              required
              value={rules[key]}
              onChange={(e) =>
                setRules({ ...rules, [key]: Number(e.target.value) })
              }
            />
          </Field>
        ))}
        <Field label="Approval route *">
          <select
            required
            value={rules.approvalRouteVersionId}
            onChange={(e) =>
              setRules({ ...rules, approvalRouteVersionId: e.target.value })
            }
          >
            <option value="">Choose overtime route</option>
            {routes.data
              ?.filter((r) => r.domain === "OVERTIME")
              .map((r) => (
                <option key={r.versionId} value={r.versionId}>
                  {r.name} · v{r.version}
                </option>
              ))}
          </select>
        </Field>
        <Field label="Applicable branch">
          <select
            value={rules.branchId ?? ""}
            onChange={(e) =>
              setRules({ ...rules, branchId: e.target.value || null })
            }
          >
            <option value="">All branches</option>
            {masters.data?.branches.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Employee category">
          <select
            value={rules.employeeCategoryId ?? ""}
            onChange={(e) =>
              setRules({ ...rules, employeeCategoryId: e.target.value || null })
            }
          >
            <option value="">All categories</option>
            {masters.data?.["employee-categories"].map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <label className="check-field">
        <input
          type="checkbox"
          checked={rules.compOffAllowed}
          onChange={(e) =>
            setRules({
              ...rules,
              compOffAllowed: e.target.checked,
              compOffLeavePolicyVersionId: e.target.checked
                ? rules.compOffLeavePolicyVersionId
                : null,
            })
          }
        />{" "}
        Allow compensatory leave instead of an overtime compensation record
      </label>
      {rules.compOffAllowed && (
        <div className="form-grid">
          <Field label="Target leave policy *">
            <select
              required
              value={rules.compOffLeavePolicyVersionId ?? ""}
              onChange={(e) =>
                setRules({
                  ...rules,
                  compOffLeavePolicyVersionId: e.target.value || null,
                })
              }
            >
              <option value="">Choose leave policy</option>
              {leaves.data?.map((p) => (
                <option key={p.versionId} value={p.versionId}>
                  {p.name} · v{p.version}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Minutes per compensatory-leave day">
            <input
              required
              type="number"
              min={1}
              max={1440}
              value={rules.minutesPerCompOffDay}
              onChange={(e) =>
                setRules({
                  ...rules,
                  minutesPerCompOffDay: Number(e.target.value),
                })
              }
            />
          </Field>
        </div>
      )}
      {routes.error && <ErrorState error={routes.error} />}{" "}
      {leaves.error && <ErrorState error={leaves.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <p className="form-hint">
        Only finalized qualifying work may be approved. One work occurrence can
        generate one compensation result. Comp-off requires a matching leave
        enrollment; expiry and payroll payments remain pending.
      </p>
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish version
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
