import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Member } from "../operations/types";
import { localDate } from "./TimeConfiguration";
import type { RunDetail } from "../payroll/PayrollRuns";
import type { Selection } from "../recruitment/types";
import type { Offer } from "../recruitment/Offers";

export type Route = {
  id: string;
  versionId: string;
  code: string;
  name: string;
  domain: string;
  version: number;
  effectiveFrom: string;
  approvers: string[];
};
type Request = {
  id: string;
  domain: string;
  resourceId: string;
  employeeId: string;
  employeeName: string;
  title: string;
  status: string;
  version: number;
  currentStep: number;
  totalSteps: number;
  myTurn: boolean;
  createdAt: string;
};
type Context = {
  offer?: Offer;
  selection?: Selection;
  requisition?: {
    code: string;
    title: string;
    positions: number;
    expectedJoiningDate: string;
    description: string;
    qualifications: string;
    experienceMonths: number;
    budget: { minimum: number; maximum: number; currency: string } | null;
  };
  payroll?: RunDetail;
  payrollInput?: {
    display_name: string;
    component_name: string;
    period_name: string;
    amount: number;
    reason: string;
  };
  salary?: {
    employeeName: string;
    fromDate: string;
    toDate: string;
    reason: string;
    componentValues: Record<string, number>;
    status: string;
  };
  overtime?: {
    reason: string;
    workDate: string;
    requestedMinutes: number;
    compensation: string;
  };
  request?: {
    reason: string;
    leaveType: string;
    fromDate: string;
    toDate: string;
    units: number;
    status: string;
  };
  balance?: { available: number; reserved: number };
  days?: { date: string; units: number; session: string; dayType: string }[];
  policy?: {
    name?: string;
    version?: number;
    fullDayMinutes?: number;
    halfDayMinutes?: number;
  };
  cancellation?: { reason: string };
  correction?: { reason: string; punch_type: string; occurred_at: string };
  schedule?: {
    workDate: string;
    shiftName: string;
    startAt: string;
    endAt: string;
    timeZone: string;
  };
};
export function Approvals({ tenantId, permissions }: PeopleProps) {
  const [selected, setSelected] = useState<Request | null>(null);
  const [comments, setComments] = useState("");
  const cache = useQueryClient();
  const q = useQuery({
    queryKey: ["approvals", tenantId],
    queryFn: () => api<Request[]>(`${base(tenantId)}/workflows/inbox`),
  });
  const context = useQuery({
    queryKey: ["approval-context", tenantId, selected?.id],
    queryFn: () =>
      api<Context>(`${base(tenantId)}/workflows/${selected!.id}/context`),
    enabled: !!selected,
  });
  const history = useQuery({
    queryKey: ["approval-history", tenantId, selected?.id],
    queryFn: () =>
      api<
        { action: string; step: number; comments: string; created_at: string }[]
      >(`${base(tenantId)}/workflows/${selected!.id}/history`),
    enabled: !!selected,
  });
  const decide = useMutation({
    mutationFn: (action: string) =>
      writeApi<Request>(
        `${base(tenantId)}/workflows/${selected!.id}/decisions`,
        { action, version: selected!.version, comments },
      ),
    onSuccess: (r) => {
      setSelected(r);
      setComments("");
      void cache.invalidateQueries({ queryKey: ["approvals", tenantId] });
      if (r.domain.startsWith("RECRUITMENT_")) {
        void cache.invalidateQueries({
          predicate: (query) =>
            query.queryKey[1] === tenantId &&
            /^(recruitment-|candidate-|selection-|manpower-|job-|requisitions$)/.test(
              String(query.queryKey[0]),
            ),
        });
      }
      void context.refetch();
      void history.refetch();
    },
  });
  return (
    <>
      <div className="eyebrow">SHARED APPROVALS</div>
      <h1>Your approval inbox</h1>
      <p className="intro">
        Review assigned requests in their configured order. Decisions and
        business changes are saved together.
      </p>
      {q.isPending ? (
        <Loading />
      ) : q.error ? (
        <ErrorState error={q.error} />
      ) : !q.data.length ? (
        <EmptyState title="No assigned approvals">
          Requests appear here when a published route assigns a step to you.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Request</th>
                  <th>State</th>
                  <th>Step</th>
                  <th>Review</th>
                </tr>
              </thead>
              <tbody>
                {q.data.map((r) => (
                  <tr key={r.id}>
                    <td>{r.employeeName}</td>
                    <td>
                      {r.title}
                      <small>{r.domain.replaceAll("_", " ")}</small>
                    </td>
                    <td>
                      <Status value={r.status} />
                    </td>
                    <td>
                      {Math.min(r.currentStep + 1, r.totalSteps)} of{" "}
                      {r.totalSteps}
                    </td>
                    <td>
                      <button
                        className="secondary"
                        onClick={() => {
                          setSelected(r);
                          setComments("");
                          decide.reset();
                        }}
                      >
                        {r.myTurn ? "Review request" : "View request"}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
      {selected && (
        <section className="panel">
          <div className="section-heading">
            <h2>{selected.title}</h2>
            <button className="text-button" onClick={() => setSelected(null)}>
              Close details
            </button>
          </div>
          <p>
            {selected.employeeName} · <Status value={selected.status} />
          </p>
          {context.isPending ? (
            <Loading />
          ) : context.error ? (
            <ErrorState error={context.error} />
          ) : (
            context.data && (
              <>
                <p>
                  <strong>Reason:</strong>{" "}
                  {context.data.cancellation?.reason ??
                    context.data.request?.reason ??
                    context.data.correction?.reason ??
                    context.data.overtime?.reason ??
                    context.data.salary?.reason ??
                    context.data.payrollInput?.reason ??
                    context.data.selection?.reason}
                </p>
                {context.data.requisition && (
                  <div>
                    <h3>{context.data.requisition.title}</h3>
                    <p>
                      {context.data.requisition.positions} requested positions ·
                      Expected joining{" "}
                      {formatDate(context.data.requisition.expectedJoiningDate)}
                    </p>
                    <p>{context.data.requisition.description}</p>
                    <p>
                      {context.data.requisition.qualifications} ·{" "}
                      {context.data.requisition.experienceMonths} months
                      experience
                    </p>
                    {context.data.requisition.budget && (
                      <p>
                        Authorized budget:{" "}
                        {context.data.requisition.budget.minimum.toFixed(2)}–
                        {context.data.requisition.budget.maximum.toFixed(2)}{" "}
                        {context.data.requisition.budget.currency}
                      </p>
                    )}
                  </div>
                )}
                {context.data.selection && (
                  <div>
                    <h3>
                      {context.data.selection.candidateName} ·{" "}
                      {context.data.selection.jobTitle}
                    </h3>
                    <p>
                      Proposed joining:{" "}
                      {formatDate(context.data.selection.proposedJoiningDate)} ·
                      Selection stage: {context.data.selection.targetStage}
                    </p>
                    {context.data.selection.compensation && (
                      <p>
                        Authorized monthly compensation:{" "}
                        {context.data.selection.compensation.monthlyAmount.toFixed(
                          2,
                        )}{" "}
                        {context.data.selection.compensation.currency}
                      </p>
                    )}
                    <p>
                      Approval reserves one approved position. The application
                      and required evaluation results are checked again in the
                      approval transaction.
                    </p>
                  </div>
                )}
                {context.data.offer && (
                  <div>
                    <h3>
                      {context.data.offer.code} · v{context.data.offer.version}{" "}
                      · {context.data.offer.candidateName}
                    </h3>
                    <p>
                      {context.data.offer.jobTitle} · Joining{" "}
                      {context.data.offer.joiningDate} · Valid until{" "}
                      {context.data.offer.expiryDate}
                    </p>
                    <p>
                      {context.data.offer.terms.workingArrangement} ·{" "}
                      {context.data.offer.terms.probationStatus}
                    </p>
                    {context.data.offer.privateTerms && (
                      <>
                        <p>
                          Authorized monthly gross:{" "}
                          {context.data.offer.privateTerms.compensation.monthlyAmount.toFixed(
                            2,
                          )}{" "}
                          {
                            context.data.offer.privateTerms.compensation
                              .currency
                          }
                        </p>
                        <ul>
                          {context.data.offer.privateTerms.calculation.lines.map(
                            (line) => (
                              <li key={line.code}>
                                {line.name} · {line.type} ·{" "}
                                {line.amount.toFixed(2)}
                              </li>
                            ),
                          )}
                        </ul>
                        <p>
                          {
                            context.data.offer.privateTerms.compensation
                              .additionalTerms
                          }
                        </p>
                      </>
                    )}
                    <a
                      href={`/recruitment/offers?offerId=${context.data.offer.id}`}
                    >
                      Review offer terms and private PDF preview
                    </a>
                    <p>
                      Approval keeps the selection's existing reservation.
                      Release and candidate response are separate authorized
                      actions.
                    </p>
                  </div>
                )}
                {context.data.payroll?.snapshot && (
                  <div>
                    <p>
                      Payroll: {context.data.payroll.run.periodName} · Revision{" "}
                      {context.data.payroll.run.currentRevision}
                    </p>
                    <p>
                      Gross {context.data.payroll.snapshot.gross.toFixed(2)} ·
                      Deductions{" "}
                      {context.data.payroll.snapshot.deductions.toFixed(2)} ·
                      Net {context.data.payroll.snapshot.net.toFixed(2)}
                    </p>
                    <div className="table-scroll">
                      <table>
                        <thead>
                          <tr>
                            <th>Employee</th>
                            <th>Payable days</th>
                            <th>Gross</th>
                            <th>Deductions</th>
                            <th>Net pay</th>
                          </tr>
                        </thead>
                        <tbody>
                          {context.data.payroll.snapshot.employees.map((e) => (
                            <tr key={e.employeeId}>
                              <td>{e.name}</td>
                              <td>{e.payableDays}</td>
                              <td>{e.calculation.gross.toFixed(2)}</td>
                              <td>{e.calculation.deductions.toFixed(2)}</td>
                              <td>{e.calculation.net.toFixed(2)}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                )}
                {context.data.payrollInput && (
                  <p>
                    {context.data.payrollInput.display_name} ·{" "}
                    {context.data.payrollInput.period_name} ·{" "}
                    {context.data.payrollInput.component_name}:{" "}
                    {context.data.payrollInput.amount.toFixed(2)}
                  </p>
                )}
                {context.data.salary && (
                  <div>
                    <p>
                      Salary assignment:{" "}
                      {formatDate(context.data.salary.fromDate)} —{" "}
                      {formatDate(context.data.salary.toDate)}
                    </p>
                    <p>Employee-specific fixed values:</p>
                    {Object.entries(context.data.salary.componentValues).map(
                      ([code, amount]) => (
                        <p key={code}>
                          {code}: {amount.toFixed(2)}
                        </p>
                      ),
                    )}
                  </div>
                )}
                {context.data.overtime && (
                  <p>
                    {formatDate(context.data.overtime.workDate)} ·{" "}
                    {context.data.overtime.requestedMinutes} minutes ·{" "}
                    {context.data.overtime.compensation.replaceAll("_", " ")}
                  </p>
                )}
                {context.data.request && (
                  <p>
                    {formatDate(context.data.request.fromDate)} —{" "}
                    {formatDate(context.data.request.toDate)} ·{" "}
                    {context.data.request.units} days ·{" "}
                    {context.data.request.leaveType}
                  </p>
                )}
                {context.data.balance && (
                  <p>
                    Current available balance: {context.data.balance.available}{" "}
                    days · Reserved: {context.data.balance.reserved} days
                  </p>
                )}
                {context.data.policy?.name && (
                  <p>
                    Policy: {context.data.policy.name} · v
                    {context.data.policy.version}
                  </p>
                )}
                {context.data.days && (
                  <div className="table-scroll">
                    <table>
                      <thead>
                        <tr>
                          <th>Date</th>
                          <th>Calendar</th>
                          <th>Session</th>
                          <th>Chargeable days</th>
                        </tr>
                      </thead>
                      <tbody>
                        {context.data.days.map((d) => (
                          <tr key={d.date}>
                            <td>{formatDate(d.date)}</td>
                            <td>{d.dayType}</td>
                            <td>{d.session}</td>
                            <td>{d.units}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
                {context.data.correction && (
                  <p>
                    Requested {context.data.correction.punch_type}:{" "}
                    {new Date(
                      context.data.correction.occurred_at,
                    ).toLocaleString()}
                  </p>
                )}
                {context.data.schedule && (
                  <p>
                    {context.data.schedule.shiftName} ·{" "}
                    {formatDate(context.data.schedule.workDate)} ·{" "}
                    {context.data.schedule.timeZone}
                  </p>
                )}
              </>
            )
          )}
          {history.data?.map((h, i) => (
            <p key={i}>
              {h.action} · Step {h.step + 1} · {h.comments} ·{" "}
              {new Date(h.created_at).toLocaleString()}
            </p>
          ))}
          {history.error && <ErrorState error={history.error} />}{" "}
          {selected.myTurn && permissions.has("workflow.act") && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                decide.mutate("APPROVE");
              }}
            >
              <Field label="Review comments *">
                <textarea
                  required
                  maxLength={1000}
                  value={comments}
                  onChange={(e) => setComments(e.target.value)}
                />
              </Field>
              {decide.error && <ErrorState error={decide.error} />}
              <div className="button-row">
                <button
                  className="primary"
                  disabled={decide.isPending || !context.data}
                >
                  Approve
                </button>
                <button
                  type="button"
                  className="secondary"
                  disabled={
                    decide.isPending || !comments.trim() || !context.data
                  }
                  onClick={() => decide.mutate("REJECT")}
                >
                  Reject
                </button>
              </div>
            </form>
          )}
        </section>
      )}
    </>
  );
}
export function ApprovalRoutes({ tenantId }: PeopleProps) {
  const [editing, setEditing] = useState<Route | null | undefined>();
  const q = useQuery({
    queryKey: ["workflow-routes", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/routes`),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">SHARED WORKFLOW CONFIGURATION</div>
          <h1>Approval routes</h1>
          <p className="intro">
            Publish a sequential route of one to five authorized approvers.
            Existing requests keep their resolved route.
          </p>
        </div>
        <button className="primary" onClick={() => setEditing(null)}>
          Create route
        </button>
      </div>
      {editing !== undefined && (
        <RouteForm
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
          <EmptyState title="No approval routes">
            Define a route before enabling approval-dependent attendance and
            leave policies.
          </EmptyState>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Route</th>
                  <th>Request type</th>
                  <th>Version</th>
                  <th>Steps</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {q.data.map((r) => (
                  <tr key={r.id}>
                    <td>
                      {r.name}
                      <small>{r.code}</small>
                    </td>
                    <td>{r.domain}</td>
                    <td>{r.version}</td>
                    <td>{r.approvers.length}</td>
                    <td>
                      <button
                        className="secondary"
                        onClick={() => setEditing(r)}
                      >
                        Publish revision
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
function RouteForm({
  tenantId,
  prior,
  done,
}: {
  tenantId: string;
  prior: Route | null;
  done: () => void;
}) {
  const [name, setName] = useState(prior?.name ?? ""),
    [code, setCode] = useState(prior?.code ?? ""),
    [domain, setDomain] = useState(prior?.domain ?? "LEAVE"),
    [effective, setEffective] = useState(prior?.effectiveFrom ?? localDate()),
    [approvers, setApprovers] = useState<string[]>(prior?.approvers ?? [""]);
  const members = useQuery({
    queryKey: ["members", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi(
        `${base(tenantId)}/workflows/routes${prior ? `/${prior.id}/versions` : ""}`,
        {
          code,
          name,
          domain,
          effectiveFrom: effective,
          approvers,
          expectedVersion: prior?.version ?? 0,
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
      <h2>{prior ? "Publish route revision" : "New approval route"}</h2>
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
        <Field label="Route name *">
          <input
            required
            maxLength={200}
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </Field>
        <Field label="Request type">
          <select
            disabled={!!prior}
            value={domain}
            onChange={(e) => setDomain(e.target.value)}
          >
            {[
              "LEAVE",
              "LEAVE_CANCELLATION",
              "REGULARIZATION",
              "OVERTIME",
              "PAYROLL_SALARY",
              "PAYROLL_RUN",
              "PAYROLL_INPUT",
              "RECRUITMENT_REQUISITION",
              "RECRUITMENT_SELECTION",
              "RECRUITMENT_OFFER",
            ].map((d) => (
              <option key={d}>{d}</option>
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
      <h3>Approver sequence</h3>
      {approvers.map((id, i) => (
        <div className="button-row" key={i}>
          <Field label={`Step ${i + 1} approver *`}>
            <select
              required
              value={id}
              onChange={(e) =>
                setApprovers(
                  approvers.map((x, j) => (i === j ? e.target.value : x)),
                )
              }
            >
              <option value="">Choose authorized user</option>
              {members.data?.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
          <button
            type="button"
            className="text-button"
            disabled={approvers.length <= 1}
            onClick={() => setApprovers(approvers.filter((_, j) => j !== i))}
          >
            Remove step
          </button>
        </div>
      ))}
      <button
        type="button"
        className="secondary"
        disabled={approvers.length >= 5}
        onClick={() => setApprovers([...approvers, ""])}
      >
        Add step
      </button>
      <p className="form-hint">
        Approvers need approval permission and organization scope. Requesters
        cannot approve their own requests. Dynamic manager routes, delegation
        and escalation remain pending.
      </p>
      {members.error && <ErrorState error={members.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish route
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
