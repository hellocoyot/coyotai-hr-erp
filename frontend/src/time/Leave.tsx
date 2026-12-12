import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate, employeeBase, useMasters } from "../people/api";
import type { Employee, Page, PeopleProps } from "../people/types";
import type { Route } from "./Approvals";
import { localDate } from "./TimeConfiguration";

type LeaveType = {
  id: string;
  code: string;
  name: string;
  paid: boolean;
  balanceTracked: boolean;
  allowHalfDay: boolean;
  status: string;
};
type Rules = {
  monthlyAccrual: number;
  maximumDays: number;
  advanceNoticeDays: number;
  backdatedDays: number;
  maximumPending: number;
  includeWeeklyOffs: boolean;
  includeHolidays: boolean;
  prorateMonthly: boolean;
  negativeLimit: number;
  approvalRouteVersionId: string;
  cancellationRouteVersionId: string;
  legalEntityId: string | null;
  branchId: string | null;
  employeeCategoryId: string | null;
  employmentTypeId: string | null;
};
type Policy = {
  id: string;
  code: string;
  name: string;
  leaveTypeId: string;
  status: string;
  version: number;
  versionId: string;
  effectiveFrom: string;
  rules: Rules;
};
type Balance = {
  employeeId: string;
  leaveTypeId: string;
  leaveType: string;
  year: number;
  credited: number;
  used: number;
  reserved: number;
  available: number;
  balanceTracked: boolean;
};
type LeaveRequest = {
  id: string;
  employeeId: string;
  employeeName: string;
  leaveTypeId: string;
  leaveType: string;
  policyVersionId: string;
  fromDate: string;
  toDate: string;
  units: number;
  reason: string;
  status: string;
  version: number;
  workflowId: string | null;
  createdAt: string;
};
type Day = { date: string; units: number; session: string; dayType: string };
type Preview = {
  days: Day[];
  units: number;
  balance: Balance;
  projectedAvailable: number;
  policyVersionId: string;
};
type Detail = {
  request: LeaveRequest;
  days: Day[];
  ledger: {
    event_type: string;
    balance_delta: number;
    reserved_delta: number;
    reason: string;
    created_at: string;
  }[];
  cancellations: { reason: string; status: string; created_at: string }[];
};

export function LeaveRequests({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const [page, setPage] = useState(0),
    [status, setStatus] = useState(""),
    [creating, setCreating] = useState(false),
    [selected, setSelected] = useState<string | null>(null);
  const cache = useQueryClient();
  const q = useQuery({
    queryKey: ["leave-requests", tenantId, own, page, status],
    queryFn: () =>
      api<Page<LeaveRequest>>(
        `${base(tenantId)}/${own ? "me/" : ""}leave-requests?page=${page}&status=${status}`,
      ),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            {own ? "EMPLOYEE SELF-SERVICE" : "LEAVE MANAGEMENT"}
          </div>
          <h1>{own ? "My leave" : "Leave applications"}</h1>
          <p className="intro">
            Calendar-aware requests with reserved balances, independent approval
            and an auditable history.
          </p>
        </div>
        {own && permissions.has("ess.leave.apply") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Apply for leave
          </button>
        )}
      </div>
      {own && <LeaveBalances tenantId={tenantId} />}{" "}
      {creating && (
        <ApplicationForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void q.refetch();
            void cache.invalidateQueries({
              queryKey: ["leave-balances", tenantId],
            });
          }}
        />
      )}
      <div className="filter-bar">
        <select
          aria-label="Leave application status"
          value={status}
          onChange={(e) => {
            setStatus(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All statuses</option>
          {[
            "DRAFT",
            "PENDING_APPROVAL",
            "APPROVED",
            "REJECTED",
            "CANCELLED",
          ].map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
      </div>
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.items.length ? (
          <EmptyState title="No leave applications">
            Applications appear here after you create them.
          </EmptyState>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Leave type</th>
                  <th>Dates</th>
                  <th>Days</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {q.data.items.map((r) => (
                  <tr key={r.id}>
                    <td>{r.employeeName}</td>
                    <td>{r.leaveType}</td>
                    <td>
                      {formatDate(r.fromDate)} — {formatDate(r.toDate)}
                    </td>
                    <td>{r.units}</td>
                    <td>
                      <Status value={r.status} />
                    </td>
                    <td>
                      <button
                        className="secondary"
                        onClick={() => setSelected(r.id)}
                      >
                        View details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {q.data && (
          <div className="pagination">
            <span>
              {q.data.total} applications · Page {page + 1}
            </span>
            <div className="button-row">
              <button
                className="secondary"
                disabled={!page}
                onClick={() => setPage(page - 1)}
              >
                Previous
              </button>
              <button
                className="secondary"
                disabled={(page + 1) * q.data.size >= q.data.total}
                onClick={() => setPage(page + 1)}
              >
                Next
              </button>
            </div>
          </div>
        )}
      </section>
      {selected && (
        <LeaveDetail
          tenantId={tenantId}
          own={own}
          id={selected}
          mayApply={permissions.has("ess.leave.apply")}
          close={() => setSelected(null)}
          changed={() => {
            void q.refetch();
            void cache.invalidateQueries({
              queryKey: ["leave-balances", tenantId],
            });
          }}
        />
      )}
    </>
  );
}
function LeaveBalances({
  tenantId,
  employeeId,
}: {
  tenantId: string;
  employeeId?: string;
}) {
  const [year, setYear] = useState(new Date().getFullYear());
  const q = useQuery({
    queryKey: ["leave-balances", tenantId, employeeId, year],
    queryFn: () =>
      api<Balance[]>(
        `${base(tenantId)}/${employeeId ? `leave-balances/${employeeId}` : "me/leave-balances"}?year=${year}`,
      ),
  });
  return (
    <section>
      <div className="section-heading">
        <h2>Leave balances</h2>
        <Field label="Leave year">
          <input
            type="number"
            min={1900}
            max={2200}
            value={year}
            onChange={(e) => setYear(Number(e.target.value))}
          />
        </Field>
      </div>
      {q.isPending ? (
        <Loading />
      ) : q.error ? (
        <ErrorState error={q.error} />
      ) : (
        <div className="metric-grid">
          {q.data.map((b) => (
            <article className="metric" key={b.leaveTypeId}>
              <span>{b.leaveType}</span>
              <strong>
                {b.balanceTracked
                  ? `${b.available} days`
                  : "Not balance tracked"}
              </strong>
              <small>
                {b.reserved} reserved · {b.used} net used
              </small>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}
function DayTable({ days }: { days: Day[] }) {
  return (
    <div className="table-scroll">
      <table>
        <thead>
          <tr>
            <th>Date</th>
            <th>Calendar classification</th>
            <th>Session</th>
            <th>Charged days</th>
          </tr>
        </thead>
        <tbody>
          {days.map((d) => (
            <tr key={d.date}>
              <td>{formatDate(d.date)}</td>
              <td>{d.dayType.replaceAll("_", " ")}</td>
              <td>{d.session}</td>
              <td>{d.units}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
function ApplicationForm({
  tenantId,
  done,
}: {
  tenantId: string;
  done: () => void;
}) {
  const [type, setType] = useState(""),
    [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(localDate()),
    [session, setSession] = useState("FULL"),
    [reason, setReason] = useState("");
  const [key] = useState(() => crypto.randomUUID());
  const types = useQuery({
    queryKey: ["own-leave-types", tenantId],
    queryFn: () => api<LeaveType[]>(`${base(tenantId)}/me/leave-types`),
  });
  const body = {
    requestKey: key,
    leaveTypeId: type,
    fromDate: from,
    toDate: to,
    session,
    reason,
    draft: false,
  };
  const signature = JSON.stringify(body);
  const [review, setReview] = useState<{
    signature: string;
    preview: Preview;
  } | null>(null);
  const preview = useMutation({
    mutationFn: () =>
      writeApi<Preview>(`${base(tenantId)}/me/leave-requests/preview`, body),
    onSuccess: (p) => setReview({ signature, preview: p }),
  });
  const save = useMutation({
    mutationFn: (draft: boolean) =>
      writeApi(`${base(tenantId)}/me/leave-requests`, { ...body, draft }),
    onSuccess: done,
  });
  const current = review?.signature === signature ? review.preview : null;
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        preview.mutate();
      }}
    >
      <h2>Apply for leave</h2>
      <fieldset disabled={preview.isPending || save.isPending}>
        <div className="form-grid">
          <Field label="Leave type *">
            <select
              required
              value={type}
              onChange={(e) => setType(e.target.value)}
            >
              <option value="">Choose leave type</option>
              {types.data
                ?.filter((t) => t.status === "ACTIVE")
                .map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name} · {t.paid ? "Paid" : "Unpaid"}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="From date *">
            <input
              required
              type="date"
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
          </Field>
          <Field label="To date *">
            <input
              required
              type="date"
              value={to}
              onChange={(e) => setTo(e.target.value)}
            />
          </Field>
          <Field label="Session">
            <select
              value={session}
              onChange={(e) => setSession(e.target.value)}
            >
              <option value="FULL">Full day</option>
              <option value="AM">Morning half day</option>
              <option value="PM">Afternoon half day</option>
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
      </fieldset>
      {types.error && <ErrorState error={types.error} />}{" "}
      {preview.error && <ErrorState error={preview.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}{" "}
      {current && (
        <>
          <h3>Review your request</h3>
          <p>
            {current.units} chargeable days ·{" "}
            {current.balance.balanceTracked
              ? `Available ${current.balance.available} · Projected ${current.projectedAvailable}`
              : "This leave type has no balance restriction."}
          </p>
          <DayTable days={current.days} />
          <p>
            Your policy’s approval route will be resolved when you submit. A
            reservation holds the requested days until the decision.
          </p>
        </>
      )}
      <div className="button-row">
        <button
          className="secondary"
          disabled={preview.isPending || save.isPending}
        >
          Preview leave days
        </button>
        <button
          type="button"
          className="primary"
          disabled={!current || save.isPending}
          onClick={() => save.mutate(false)}
        >
          Submit for approval
        </button>
        <button
          type="button"
          className="secondary"
          disabled={!current || save.isPending}
          onClick={() => save.mutate(true)}
        >
          Save draft
        </button>
        <button type="button" className="text-button" onClick={done}>
          Cancel
        </button>
      </div>
      <p className="form-hint">
        A work/off/holiday schedule and leave enrollment are required for every
        date. Applications spanning a policy boundary or leave year must be
        split.
      </p>
    </form>
  );
}
function LeaveDetail({
  tenantId,
  own,
  id,
  mayApply,
  close,
  changed,
}: {
  tenantId: string;
  own: boolean;
  id: string;
  mayApply: boolean;
  close: () => void;
  changed: () => void;
}) {
  const [reason, setReason] = useState("");
  const q = useQuery({
    queryKey: ["leave-detail", tenantId, id, own],
    queryFn: () =>
      api<Detail>(`${base(tenantId)}/${own ? "me/" : ""}leave-requests/${id}`),
  });
  const command = useMutation({
    mutationFn: (action: string) =>
      writeApi(`${base(tenantId)}/me/leave-requests/${id}/${action}`, {
        version: q.data!.request.version,
        reason,
      }),
    onSuccess: () => {
      setReason("");
      void q.refetch();
      changed();
    },
  });
  return (
    <section className="panel">
      <div className="section-heading">
        <h2>Leave application details</h2>
        <button className="text-button" onClick={close}>
          Close details
        </button>
      </div>
      {q.isPending ? (
        <Loading />
      ) : q.error ? (
        <ErrorState error={q.error} />
      ) : (
        <>
          <h3>
            {q.data.request.employeeName} · {q.data.request.leaveType}
          </h3>
          <p>
            {q.data.request.reason} · <Status value={q.data.request.status} />
          </p>
          <DayTable days={q.data.days} />
          <h3>Balance history</h3>
          {q.data.ledger.map((l, i) => (
            <p key={i}>
              {l.event_type.replaceAll("_", " ")} · Balance {l.balance_delta} ·
              Reserved {l.reserved_delta} · {l.reason}
            </p>
          ))}
          {q.data.cancellations.map((c, i) => (
            <p key={i}>
              Cancellation: <Status value={c.status} /> · {c.reason}
            </p>
          ))}
          {own &&
            mayApply &&
            ["DRAFT", "PENDING_APPROVAL", "APPROVED"].includes(
              q.data.request.status,
            ) && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  command.mutate("cancel");
                }}
              >
                <Field
                  label={
                    q.data.request.status === "APPROVED"
                      ? "Cancellation reason *"
                      : "Action reason *"
                  }
                >
                  <textarea
                    required
                    maxLength={1000}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                  />
                </Field>
                {command.error && <ErrorState error={command.error} />}
                <div className="button-row">
                  {q.data.request.status === "DRAFT" && (
                    <button
                      type="button"
                      className="primary"
                      disabled={!reason.trim() || command.isPending}
                      onClick={() => command.mutate("submit")}
                    >
                      Submit draft
                    </button>
                  )}
                  <button
                    className="secondary"
                    disabled={
                      command.isPending ||
                      q.data.cancellations.some((c) => c.status === "PENDING")
                    }
                  >
                    {q.data.request.status === "APPROVED"
                      ? "Request full cancellation"
                      : "Withdraw application"}
                  </button>
                </div>
              </form>
            )}
        </>
      )}
    </section>
  );
}

export function EmployeePicker({
  tenantId,
  value,
  onChange,
}: {
  tenantId: string;
  value: string;
  onChange: (id: string) => void;
}) {
  const [search, setSearch] = useState("");
  const q = useQuery({
    queryKey: ["leave-employee-picker", tenantId, search],
    queryFn: () =>
      api<Page<Employee>>(
        `${employeeBase(tenantId)}?search=${encodeURIComponent(search)}&recordStatus=ACTIVE&size=50`,
      ),
  });
  return (
    <>
      <Field label="Search employees">
        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Name or employee code"
        />
      </Field>
      <Field label="Employee *">
        <select
          required
          value={value}
          onChange={(e) => onChange(e.target.value)}
        >
          <option value="">Choose employee</option>
          {q.data?.items.map((e) => (
            <option key={e.id} value={e.id}>
              {e.displayName} · {e.employeeCode}
            </option>
          ))}
        </select>
      </Field>
      {q.error && <ErrorState error={q.error} />}
    </>
  );
}
export function LeaveConfiguration({ tenantId, permissions }: PeopleProps) {
  const [tab, setTab] = useState("types"),
    [editing, setEditing] = useState<Policy | null | undefined>();
  const types = useQuery({
    queryKey: ["leave-types", tenantId],
    queryFn: () => api<LeaveType[]>(`${base(tenantId)}/leave-types`),
  });
  const policies = useQuery({
    queryKey: ["leave-policies", tenantId],
    queryFn: () => api<Policy[]>(`${base(tenantId)}/leave-policies`),
  });
  return (
    <>
      <div className="eyebrow">LEAVE CONFIGURATION</div>
      <h1>Leave policies & balances</h1>
      <p className="intro">
        Configure entitlement rules, enroll employees for explicit dates, and
        record auditable balance events.
      </p>
      <div className="profile-tabs">
        {["types", "policies", "enrollment", "balances"].map((t) => (
          <button
            key={t}
            onClick={() => {
              setTab(t);
              setEditing(undefined);
            }}
            aria-pressed={tab === t}
          >
            {t}
          </button>
        ))}
      </div>
      {tab === "types" && (
        <>
          <TypeForm tenantId={tenantId} done={() => void types.refetch()} />
          <section className="panel">
            <h2>Leave types</h2>
            {types.error && <ErrorState error={types.error} />}{" "}
            {types.data?.map((t) => (
              <p key={t.id}>
                <strong>{t.name}</strong> · {t.code} ·{" "}
                {t.paid ? "Paid" : "Unpaid"} ·{" "}
                {t.balanceTracked
                  ? "Balance tracked"
                  : "No balance restriction"}{" "}
                · {t.allowHalfDay ? "Half days allowed" : "Full days only"}
              </p>
            ))}
          </section>
        </>
      )}
      {tab === "policies" && (
        <>
          <button className="primary" onClick={() => setEditing(null)}>
            Create policy
          </button>
          {editing !== undefined && (
            <PolicyForm
              key={editing?.id ?? "new"}
              tenantId={tenantId}
              types={types.data ?? []}
              prior={editing}
              done={() => {
                setEditing(undefined);
                void policies.refetch();
              }}
            />
          )}
          <section className="panel">
            {policies.error && <ErrorState error={policies.error} />}{" "}
            {policies.data?.map((p) => (
              <article key={p.id} className="period-row">
                <div>
                  <h3>
                    {p.name} · v{p.version}
                  </h3>
                  <p>
                    {p.rules.monthlyAccrual} days monthly ·{" "}
                    {p.rules.prorateMonthly ? "Prorated" : "Full months"} ·
                    Maximum {p.rules.maximumDays} days per request
                  </p>
                  <p>
                    Weekly offs{" "}
                    {p.rules.includeWeeklyOffs ? "included" : "excluded"} ·
                    Holidays {p.rules.includeHolidays ? "included" : "excluded"}
                  </p>
                </div>
                <button className="secondary" onClick={() => setEditing(p)}>
                  Publish revision
                </button>
              </article>
            ))}
          </section>
        </>
      )}
      {tab === "enrollment" && (
        <EnrollmentForm tenantId={tenantId} policies={policies.data ?? []} />
      )}
      {tab === "balances" && (
        <BalanceAdministration
          tenantId={tenantId}
          permissions={permissions}
          types={types.data ?? []}
        />
      )}
    </>
  );
}
function TypeForm({ tenantId, done }: { tenantId: string; done: () => void }) {
  const [code, setCode] = useState(""),
    [name, setName] = useState(""),
    [paid, setPaid] = useState(true),
    [tracked, setTracked] = useState(true),
    [half, setHalf] = useState(false);
  const save = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/leave-types`, {
        code,
        name,
        paid,
        balanceTracked: tracked,
        allowHalfDay: half,
      }),
    onSuccess: () => {
      setCode("");
      setName("");
      done();
    },
  });
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>Create leave type</h2>
      <div className="form-grid">
        <Field label="Code *">
          <input
            required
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
      </div>
      {(
        [
          ["Paid", paid, setPaid],
          ["Track balance", tracked, setTracked],
          ["Allow half days", half, setHalf],
        ] as const
      ).map(([label, value, set]) => (
        <label className="check-field" key={label}>
          <input
            type="checkbox"
            checked={value}
            onChange={(e) => set(e.target.checked)}
          />
          {label}
        </label>
      ))}
      {save.error && <ErrorState error={save.error} />}
      <button className="primary" disabled={save.isPending}>
        Create type
      </button>
    </form>
  );
}
function PolicyForm({
  tenantId,
  types,
  prior,
  done,
}: {
  tenantId: string;
  types: LeaveType[];
  prior: Policy | null;
  done: () => void;
}) {
  const [section, setSection] = useState("general"),
    [code, setCode] = useState(prior?.code ?? ""),
    [name, setName] = useState(prior?.name ?? ""),
    [type, setType] = useState(prior?.leaveTypeId ?? ""),
    [effective, setEffective] = useState(prior?.effectiveFrom ?? localDate());
  const [rules, setRules] = useState<Rules>(
    prior?.rules ?? {
      monthlyAccrual: 0,
      maximumDays: 30,
      advanceNoticeDays: 0,
      backdatedDays: 0,
      maximumPending: 5,
      includeWeeklyOffs: false,
      includeHolidays: false,
      prorateMonthly: true,
      negativeLimit: 0,
      approvalRouteVersionId: "",
      cancellationRouteVersionId: "",
      legalEntityId: null,
      branchId: null,
      employeeCategoryId: null,
      employmentTypeId: null,
    },
  );
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
  });
  const masters = useMasters(tenantId);
  const save = useMutation({
    mutationFn: () =>
      writeApi(
        `${base(tenantId)}/leave-policies${prior ? `/${prior.id}/versions` : ""}`,
        {
          code,
          name,
          leaveTypeId: type,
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
      <h2>{prior ? "Publish leave policy revision" : "New leave policy"}</h2>
      <div className="profile-tabs">
        {["general", "rules", "assignment", "review"].map((s) => (
          <button
            type="button"
            key={s}
            aria-pressed={section === s}
            onClick={() => setSection(s)}
          >
            {s}
          </button>
        ))}
      </div>
      {section === "general" && (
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
          <Field label="Leave type *">
            <select
              required
              disabled={!!prior}
              value={type}
              onChange={(e) => setType(e.target.value)}
            >
              <option value="">Choose leave type</option>
              {types.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Effective from *">
            <input
              required
              type="date"
              value={effective}
              onChange={(e) => setEffective(e.target.value)}
            />
          </Field>
        </div>
      )}
      {section === "rules" && (
        <>
          <div className="form-grid">
            {(
              [
                ["monthlyAccrual", "Monthly accrual days"],
                ["maximumDays", "Maximum days per request"],
                ["advanceNoticeDays", "Advance notice days"],
                ["backdatedDays", "Backdated allowance days"],
                ["maximumPending", "Maximum pending requests"],
                ["negativeLimit", "Permitted negative balance"],
              ] as const
            ).map(([key, label]) => (
              <Field key={key} label={label}>
                <input
                  type="number"
                  required
                  min={0}
                  max={366}
                  step={
                    key === "monthlyAccrual" ||
                    key === "maximumDays" ||
                    key === "negativeLimit"
                      ? "0.0001"
                      : "1"
                  }
                  value={rules[key]}
                  onChange={(e) =>
                    setRules({ ...rules, [key]: Number(e.target.value) })
                  }
                />
              </Field>
            ))}
          </div>
          {(
            [
              ["includeWeeklyOffs", "Charge weekly offs"],
              ["includeHolidays", "Charge holidays"],
              ["prorateMonthly", "Prorate partial months"],
            ] as const
          ).map(([key, label]) => (
            <label className="check-field" key={key}>
              <input
                type="checkbox"
                checked={rules[key]}
                onChange={(e) =>
                  setRules({ ...rules, [key]: e.target.checked })
                }
              />
              {label}
            </label>
          ))}
          <div className="form-grid">
            {(
              [
                ["approvalRouteVersionId", "LEAVE", "Leave approval route *"],
                [
                  "cancellationRouteVersionId",
                  "LEAVE_CANCELLATION",
                  "Cancellation approval route *",
                ],
              ] as const
            ).map(([key, domain, label]) => (
              <Field key={key} label={label}>
                <select
                  required
                  value={rules[key]}
                  onChange={(e) =>
                    setRules({ ...rules, [key]: e.target.value })
                  }
                >
                  <option value="">Choose route</option>
                  {routes.data
                    ?.filter((r) => r.domain === domain)
                    .map((r) => (
                      <option key={r.versionId} value={r.versionId}>
                        {r.name} · v{r.version}
                      </option>
                    ))}
                </select>
              </Field>
            ))}
          </div>
        </>
      )}
      {section === "assignment" && (
        <>
          <p>
            These eligibility limits are checked against dated employment.
            Enrollment below explicitly assigns the version to an employee and
            prevents overlapping policies.
          </p>
          <div className="form-grid">
            {(
              [
                ["legalEntityId", "legal-entities", "Legal entity"],
                ["branchId", "branches", "Branch"],
                [
                  "employeeCategoryId",
                  "employee-categories",
                  "Employee category",
                ],
                ["employmentTypeId", "employment-types", "Employment type"],
              ] as const
            ).map(([key, kind, label]) => (
              <Field key={key} label={label}>
                <select
                  value={rules[key] ?? ""}
                  onChange={(e) =>
                    setRules({ ...rules, [key]: e.target.value || null })
                  }
                >
                  <option value="">Any eligible employee</option>
                  {masters.data?.[kind].map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.name}
                    </option>
                  ))}
                </select>
              </Field>
            ))}
          </div>
        </>
      )}
      {section === "review" && (
        <>
          <h3>{name || "Unnamed policy"}</h3>
          <p>
            {rules.monthlyAccrual} days per completed month.{" "}
            {rules.prorateMonthly
              ? "Partial months are prorated by eligible calendar days."
              : "Only full-month enrollments may accrue."}
          </p>
          <p>
            Up to {rules.maximumDays} days per application;{" "}
            {rules.maximumPending} pending applications.{" "}
            {rules.advanceNoticeDays} days notice; {rules.backdatedDays} days
            backdated allowance.
          </p>
          <p>
            Weekly offs {rules.includeWeeklyOffs ? "charged" : "excluded"};
            holidays {rules.includeHolidays ? "charged" : "excluded"}. Negative
            balance limit: {rules.negativeLimit} days.
          </p>
          <p className="form-hint">
            Calendar-year balances. Carry-forward, expiry, encashment, probation
            rules and supporting-document workflows remain pending.
          </p>
        </>
      )}
      {routes.error && <ErrorState error={routes.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button
          className="primary"
          disabled={
            save.isPending ||
            !code ||
            !name ||
            !type ||
            !effective ||
            !rules.approvalRouteVersionId ||
            !rules.cancellationRouteVersionId
          }
        >
          Publish policy version
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
function EnrollmentForm({
  tenantId,
  policies,
}: {
  tenantId: string;
  policies: Policy[];
}) {
  const [employee, setEmployee] = useState(""),
    [policy, setPolicy] = useState(""),
    [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(`${new Date().getFullYear()}-12-31`);
  const versions = useQuery({
    queryKey: ["leave-policy-versions", tenantId],
    queryFn: () => api<Policy[]>(`${base(tenantId)}/leave-policy-versions`),
  });
  const enrollments = useQuery({
    queryKey: ["leave-enrollments", tenantId, employee],
    queryFn: () =>
      api<Enrollment[]>(
        `${base(tenantId)}/leave-enrollments?employeeId=${employee}`,
      ),
    enabled: !!employee,
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/leave-enrollments`, {
        employeeId: employee,
        policyVersionId: policy,
        fromDate: from,
        toDate: to,
      }),
    onSuccess: () => enrollments.refetch(),
  });
  return (
    <>
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault();
          save.mutate();
        }}
      >
        <h2>Enroll an employee</h2>
        <EmployeePicker
          tenantId={tenantId}
          value={employee}
          onChange={setEmployee}
        />
        <div className="form-grid">
          <Field label="Policy version *">
            <select
              required
              value={policy}
              onChange={(e) => setPolicy(e.target.value)}
            >
              <option value="">Choose active policy</option>
              {(versions.data ?? policies)
                .filter((p) => p.status === "ACTIVE")
                .map((p) => (
                  <option key={p.versionId} value={p.versionId}>
                    {p.name} · v{p.version}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="From *">
            <input
              required
              type="date"
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
          </Field>
          <Field label="To *">
            <input
              required
              type="date"
              value={to}
              onChange={(e) => setTo(e.target.value)}
            />
          </Field>
        </div>
        {save.error && <ErrorState error={save.error} />}{" "}
        {save.isSuccess && (
          <p role="status">Employee enrolled for the selected dates.</p>
        )}
        <button className="primary" disabled={save.isPending}>
          Create enrollment
        </button>
        <p className="form-hint">
          Enrollments cannot overlap for the same employee and leave type. Split
          them at policy and employment boundaries.
        </p>
      </form>
      {versions.error && <ErrorState error={versions.error} />}{" "}
      {employee && (
        <section className="panel">
          <h2>Existing enrollments</h2>
          {enrollments.isPending ? (
            <Loading />
          ) : enrollments.error ? (
            <ErrorState error={enrollments.error} />
          ) : (
            enrollments.data?.map((e) => (
              <EnrollmentRow
                key={e.id}
                tenantId={tenantId}
                enrollment={e}
                changed={() => void enrollments.refetch()}
              />
            ))
          )}
        </section>
      )}
    </>
  );
}
type Enrollment = {
  id: string;
  from_date: string;
  to_date: string;
  version: number;
  policy_name: string;
  policy_version: number;
  leave_type: string;
};
function EnrollmentRow({
  tenantId,
  enrollment: e,
  changed,
}: {
  tenantId: string;
  enrollment: Enrollment;
  changed: () => void;
}) {
  const [ending, setEnding] = useState(false),
    [to, setTo] = useState(localDate()),
    [reason, setReason] = useState("");
  const end = useMutation({
    mutationFn: () =>
      writeApi(
        `${base(tenantId)}/leave-enrollments/${e.id}/end`,
        { toDate: to, version: e.version, reason },
        "PATCH",
      ),
    onSuccess: () => {
      setEnding(false);
      setReason("");
      changed();
    },
  });
  return (
    <article className="period-row">
      <div>
        <h3>
          {e.leave_type} · {e.policy_name} v{e.policy_version}
        </h3>
        <p>
          {formatDate(e.from_date)} — {formatDate(e.to_date)}
        </p>
        {e.to_date > localDate() && (
          <button className="text-button" onClick={() => setEnding(!ending)}>
            End this enrollment
          </button>
        )}
      </div>
      {ending && (
        <form
          onSubmit={(event) => {
            event.preventDefault();
            end.mutate();
          }}
        >
          <Field label="New end date *">
            <input
              required
              type="date"
              min={localDate() > e.from_date ? localDate() : e.from_date}
              max={e.to_date}
              value={to}
              onChange={(event) => setTo(event.target.value)}
            />
          </Field>
          <Field label="Reason *">
            <input
              required
              maxLength={1000}
              value={reason}
              onChange={(event) => setReason(event.target.value)}
            />
          </Field>
          {end.error && <ErrorState error={end.error} />}
          <button className="secondary" disabled={end.isPending}>
            End enrollment
          </button>
        </form>
      )}
    </article>
  );
}
function BalanceAdministration({
  tenantId,
  permissions,
  types,
}: {
  tenantId: string;
  permissions: Set<string>;
  types: LeaveType[];
}) {
  const [employee, setEmployee] = useState(""),
    [type, setType] = useState(""),
    [days, setDays] = useState(""),
    [year, setYear] = useState(new Date().getFullYear()),
    [reason, setReason] = useState(""),
    [month, setMonth] = useState(localDate().slice(0, 7)),
    [key, setKey] = useState(() => crypto.randomUUID());
  const cache = useQueryClient();
  const adjust = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/leave-adjustments`, {
        requestKey: key,
        employeeId: employee,
        leaveTypeId: type,
        year,
        days: Number(days),
        reason,
      }),
    onSuccess: () => {
      setKey(crypto.randomUUID());
      setDays("");
      setReason("");
      void cache.invalidateQueries({ queryKey: ["leave-balances", tenantId] });
    },
  });
  const accrue = useMutation({
    mutationFn: () =>
      writeApi<number>(`${base(tenantId)}/leave-accruals`, { month }),
    onSuccess: () =>
      cache.invalidateQueries({ queryKey: ["leave-balances", tenantId] }),
  });
  return (
    <>
      <section className="panel">
        <h2>Employee balances & adjustments</h2>
        <EmployeePicker
          tenantId={tenantId}
          value={employee}
          onChange={setEmployee}
        />
        {employee && (
          <LeaveBalances tenantId={tenantId} employeeId={employee} />
        )}{" "}
        {permissions.has("leave.balance.adjust") && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              adjust.mutate();
            }}
          >
            <div className="form-grid">
              <Field label="Leave type *">
                <select
                  required
                  value={type}
                  onChange={(e) => setType(e.target.value)}
                >
                  <option value="">Choose type</option>
                  {types.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Leave year">
                <input
                  required
                  type="number"
                  min={1900}
                  max={2200}
                  value={year}
                  onChange={(e) => setYear(Number(e.target.value))}
                />
              </Field>
              <Field label="Days (+ credit / − debit) *">
                <input
                  required
                  type="number"
                  step="0.0001"
                  value={days}
                  onChange={(e) => setDays(e.target.value)}
                />
              </Field>
              <Field label="Reason *">
                <input
                  required
                  maxLength={1000}
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                />
              </Field>
            </div>
            {adjust.error && <ErrorState error={adjust.error} />}{" "}
            {adjust.isSuccess && (
              <p role="status">Adjustment recorded in the immutable ledger.</p>
            )}
            <button
              className="primary"
              disabled={!employee || adjust.isPending}
            >
              Record adjustment
            </button>
          </form>
        )}
      </section>
      {permissions.has("leave.accrue") && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            accrue.mutate();
          }}
        >
          <h2>Accrue a completed month</h2>
          <p>
            Each enrollment and month can credit once. Repeating a completed run
            does not add a second credit.
          </p>
          <Field label="Accrual month *">
            <input
              required
              type="month"
              value={month}
              onChange={(e) => setMonth(e.target.value)}
            />
          </Field>
          {accrue.error && <ErrorState error={accrue.error} />}{" "}
          {accrue.isSuccess && (
            <p role="status">{accrue.data} new enrollment credits recorded.</p>
          )}
          <button className="primary" disabled={accrue.isPending}>
            Run monthly accrual
          </button>
        </form>
      )}
    </>
  );
}
