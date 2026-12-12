import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, writeApi } from "../api";
import { Loading, ErrorState, EmptyState, Status } from "../components";
import { base, employeeBase, formatDate, useMasters } from "../people/api";
import { Field } from "../people/EmployeeForms";
import type { Page, PeopleProps, Employee } from "../people/types";
import type {
  Template,
  Member,
  Onboarding as Instance,
  OnboardingDetail,
  Task,
  TaskInput,
} from "./types";

export function OnboardingList({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState("");
  const [branch, setBranch] = useState("");
  const [department, setDepartment] = useState("");
  const [starting, setStarting] = useState(false);
  const records = useQuery({
    queryKey: ["onboarding", tenantId, own, page, status, branch, department],
    queryFn: () =>
      api<Page<Instance>>(
        `${base(tenantId)}/${own ? "me/" : ""}onboarding?page=${page}&status=${status}&branchId=${branch}&departmentId=${department}`,
      ),
  });
  const route = own ? "/self-service/onboarding" : "/onboarding";
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">{own ? "MY ONBOARDING" : "PEOPLE"}</div>
          <h1>{own ? "Your joining checklist" : "Employee onboarding"}</h1>
          <p className="intro">
            {own
              ? "Track your joining tasks and complete the items assigned to you."
              : "Coordinate joining tasks without changing employment or account access."}
          </p>
        </div>
        {!own && (
          <div className="button-row">
            {permissions.has("onboarding.template.manage") && (
              <Link className="secondary button" to="/onboarding/templates">
                Manage templates
              </Link>
            )}
            {permissions.has("onboarding.create") && (
              <button
                className="primary"
                onClick={() => setStarting(!starting)}
              >
                Start onboarding
              </button>
            )}
          </div>
        )}
      </div>
      {!own && (
        <OnboardingFilters
          tenantId={tenantId}
          status={status}
          branch={branch}
          department={department}
          changed={(key, value) => {
            setPage(0);
            if (key === "status") setStatus(value);
            if (key === "branch") setBranch(value);
            if (key === "department") setDepartment(value);
          }}
        />
      )}
      {starting && (
        <StartOnboarding
          tenantId={tenantId}
          cancel={() => setStarting(false)}
        />
      )}
      <section className="panel">
        {records.isPending ? (
          <Loading>Loading onboarding…</Loading>
        ) : records.error ? (
          <ErrorState error={records.error} retry={() => records.refetch()} />
        ) : !records.data.items.length ? (
          <EmptyState
            title={own ? "No onboarding assigned" : "No onboarding records"}
          >
            {own
              ? "HR will assign a checklist when your joining process begins."
              : "Create a checklist template and start onboarding for an eligible employee."}
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>{own ? "Onboarding" : "Employee"}</th>
                  <th>Organization</th>
                  <th>Progress</th>
                  <th>Expected completion</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {records.data.items.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <Link className="employee-link" to={`${route}/${row.id}`}>
                        <span>
                          <strong>
                            {row.employeeName ?? "Assigned onboarding"}
                          </strong>
                          <small>{row.employeeCode ?? ""}</small>
                        </span>
                      </Link>
                    </td>
                    <td>
                      {row.department ?? "—"}
                      <small>{row.branch ?? "—"}</small>
                    </td>
                    <td>
                      <Progress value={row.percentage} />
                      <small>
                        {row.completedTasks} / {row.totalTasks} tasks ·{" "}
                        {row.pendingMandatory} required pending
                      </small>
                    </td>
                    <td>{formatDate(row.expectedCompletionDate)}</td>
                    <td>
                      <Status value={row.status} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {records.data && (
          <div className="pagination">
            <span>
              {records.data.total} records · Page {page + 1}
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
                disabled={(page + 1) * records.data.size >= records.data.total}
                onClick={() => setPage(page + 1)}
              >
                Next
              </button>
            </div>
          </div>
        )}
      </section>
    </>
  );
}
function OnboardingFilters({
  tenantId,
  status,
  branch,
  department,
  changed,
}: {
  tenantId: string;
  status: string;
  branch: string;
  department: string;
  changed: (key: string, value: string) => void;
}) {
  const masters = useMasters(tenantId);
  return (
    <div className="filter-bar">
      <select
        aria-label="Onboarding status"
        value={status}
        onChange={(e) => changed("status", e.target.value)}
      >
        <option value="">All statuses</option>
        {["IN_PROGRESS", "COMPLETED", "CANCELLED"].map((s) => (
          <option key={s}>{s}</option>
        ))}
      </select>
      <select
        aria-label="Onboarding branch"
        value={branch}
        onChange={(e) => changed("branch", e.target.value)}
      >
        <option value="">All branches</option>
        {masters.data?.branches.map((m) => (
          <option key={m.id} value={m.id}>
            {m.name}
          </option>
        ))}
      </select>
      <select
        aria-label="Onboarding department"
        value={department}
        onChange={(e) => changed("department", e.target.value)}
      >
        <option value="">All departments</option>
        {masters.data?.departments.map((m) => (
          <option key={m.id} value={m.id}>
            {m.name}
          </option>
        ))}
      </select>
      {masters.error && <ErrorState error={masters.error} />}
    </div>
  );
}
function StartOnboarding({
  tenantId,
  cancel,
}: {
  tenantId: string;
  cancel: () => void;
}) {
  const [search, setSearch] = useState("");
  const [employee, setEmployee] = useState("");
  const [template, setTemplate] = useState("");
  const [hr, setHr] = useState("");
  const [start, setStart] = useState(new Date().toISOString().slice(0, 10));
  const [expected, setExpected] = useState("");
  const [requestKey] = useState(() => crypto.randomUUID());
  const navigate = useNavigate();
  const people = useQuery({
    queryKey: ["onboarding-employees", tenantId, search],
    queryFn: () =>
      api<Page<Employee>>(
        `${employeeBase(tenantId)}?size=100&recordStatus=ACTIVE&search=${encodeURIComponent(search)}`,
      ),
  });
  const templates = useQuery({
    queryKey: ["onboarding-templates", tenantId],
    queryFn: () => api<Template[]>(`${base(tenantId)}/onboarding/templates`),
  });
  const members = useQuery({
    queryKey: ["membership-directory", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi<OnboardingDetail>(`${base(tenantId)}/onboarding`, {
        requestKey,
        employeeId: employee,
        templateVersionId: template,
        assignedHrId: hr,
        startDate: start,
        expectedCompletionDate: expected,
      }),
    onSuccess: (result) => navigate(`/onboarding/${result.onboarding.id}`),
  });
  return (
    <form
      className="panel form-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>Start employee onboarding</h2>
      <div className="form-grid">
        <Field label="Employee">
          <input
            aria-label="Search onboarding employees"
            placeholder="Search employee name or code"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <select
            required
            value={employee}
            onChange={(e) => setEmployee(e.target.value)}
          >
            <option value="">Select employee</option>
            {people.data?.items.map((e) => (
              <option key={e.id} value={e.id}>
                {e.displayName} · {e.employeeCode}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Published checklist">
          <select
            required
            value={template}
            onChange={(e) => setTemplate(e.target.value)}
          >
            <option value="">Select template version</option>
            {templates.data
              ?.filter((t) => t.status === "ACTIVE")
              .map((t) => (
                <option key={t.versionId} value={t.versionId}>
                  {t.name} · version {t.version}
                </option>
              ))}
          </select>
        </Field>
        <Field label="Assigned HR">
          <select required value={hr} onChange={(e) => setHr(e.target.value)}>
            <option value="">Select authorized HR user</option>
            {members.data?.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Start date">
          <input
            type="date"
            required
            value={start}
            onChange={(e) => setStart(e.target.value)}
          />
        </Field>
        <Field label="Expected completion">
          <input
            type="date"
            required
            min={start}
            value={expected}
            onChange={(e) => setExpected(e.target.value)}
          />
        </Field>
      </div>
      {(people.error || templates.error || members.error) && (
        <ErrorState
          error={(people.error ?? templates.error ?? members.error)!}
        />
      )}
      <p className="form-hint">
        Employee-owned tasks require an existing linked employee account.
        Assignees must already have the appropriate task permission.
      </p>
      {save.error && <ErrorState error={save.error} />}
      <div className="form-actions">
        <button type="button" className="secondary" onClick={cancel}>
          Cancel
        </button>
        <button className="primary" disabled={save.isPending}>
          Create onboarding
        </button>
      </div>
    </form>
  );
}
export function OnboardingDetails({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const { id = "" } = useParams();
  const cache = useQueryClient();
  const [cancelling,setCancelling]=useState(false);
  const [cancelReason,setCancelReason]=useState('');
  const query = useQuery({
    queryKey: ["onboarding-detail", tenantId, id, own],
    queryFn: () =>
      api<OnboardingDetail>(
        `${base(tenantId)}/${own ? "me/" : ""}onboarding/${id}`,
      ),
  });
  const finalize = useMutation({
    mutationFn: () =>
      writeApi<OnboardingDetail>(
        `${base(tenantId)}/onboarding/${id}/complete`,
        {
          version: query.data!.onboarding.version,
          comments: "Onboarding finalized after checklist review",
        },
      ),
    onSuccess: async () => {
      await cache.invalidateQueries({
        queryKey: ["onboarding-detail", tenantId, id],
      });
      await cache.invalidateQueries({ queryKey: ["onboarding", tenantId] });
      await cache.invalidateQueries({ queryKey: ["ess-dashboard", tenantId] });
    },
  });
  const cancel=useMutation({mutationFn:()=>writeApi<OnboardingDetail>(`${base(tenantId)}/onboarding/${id}/cancel`,{version:query.data!.onboarding.version,comments:cancelReason}),onSuccess:async()=>{setCancelling(false);await cache.invalidateQueries({queryKey:['onboarding-detail',tenantId,id]});await cache.invalidateQueries({queryKey:['onboarding',tenantId]});}});
  if (query.isPending) return <Loading>Loading checklist…</Loading>;
  if (query.error)
    return <ErrorState error={query.error} retry={() => query.refetch()} />;
  const { onboarding: o, tasks, history } = query.data;
  return (
    <>
      <Link
        className="back-link"
        to={own ? "/self-service/onboarding" : "/onboarding"}
      >
        Back to onboarding
      </Link>
      <div className="page-heading">
        <div>
          <div className="eyebrow">JOINING CHECKLIST</div>
          <h1>{o.employeeName ?? "Your onboarding"}</h1>
          <p className="intro">
            {o.employeeCode} · Expected completion{" "}
            {formatDate(o.expectedCompletionDate)}
          </p>
        </div>
        <Status value={o.status} />
      </div>
      <section className="panel onboarding-progress">
        <Progress value={o.percentage} />
        <p>
          {o.completedTasks} of {o.totalTasks} tasks completed ·{" "}
          {o.pendingMandatory} required tasks pending
        </p>
        {!own &&
          permissions.has("onboarding.complete") &&
          o.status === "IN_PROGRESS" && (
            <button
              className="primary"
              disabled={finalize.isPending || o.pendingMandatory > 0}
              onClick={() => finalize.mutate()}
            >
              Finalize onboarding
            </button>
          )}
        {finalize.error && <ErrorState error={finalize.error} />}
        {!own&&permissions.has('onboarding.complete')&&o.status==='IN_PROGRESS'&&<button className="text-button" onClick={()=>setCancelling(!cancelling)}>Cancel onboarding</button>}
        {cancelling&&<form onSubmit={e=>{e.preventDefault();cancel.mutate();}}><Field label="Cancellation reason"><textarea required maxLength={1000} value={cancelReason} onChange={e=>setCancelReason(e.target.value)}/></Field>{cancel.error&&<ErrorState error={cancel.error}/>}<button className="secondary" disabled={cancel.isPending}>Confirm cancellation</button></form>}
      </section>
      <div className="checklist">
        {tasks.map((task) => (
          <TaskCard
            key={`${task.id}-${task.version}`}
            task={task}
            tenantId={tenantId}
            permissions={permissions}
            locked={o.status !== "IN_PROGRESS"}
            changed={() => query.refetch()}
          />
        ))}
      </div>
      <section className="panel section-gap">
        <div className="panel-heading">
          <h2>Activity history</h2>
        </div>
        <ol className="history-list">
          {history.map((event) => (
            <li key={event.id}>
              <div className="history-date">
                {new Date(event.createdAt).toLocaleString()}
              </div>
              <div>
                <h3>{event.action.toLowerCase().replaceAll("_", " ")}</h3>
                <p>
                  {event.comments ??
                    `${event.fromStatus ?? ""} → ${event.toStatus}`}
                </p>
              </div>
            </li>
          ))}
        </ol>
      </section>
    </>
  );
}
export function AssignedOnboardingTasks({
  tenantId,
  permissions,
}: PeopleProps) {
  const query = useQuery({
    queryKey: ["assigned-onboarding-tasks", tenantId],
    queryFn: () => api<Task[]>(`${base(tenantId)}/me/onboarding-tasks`),
  });
  return (
    <>
      <div className="eyebrow">YOUR ASSIGNMENTS</div>
      <h1>Onboarding tasks</h1>
      <p className="intro">
        Only tasks explicitly assigned to your account appear here.
      </p>
      {query.isPending ? (
        <Loading />
      ) : query.error ? (
        <ErrorState error={query.error} />
      ) : !query.data.length ? (
        <EmptyState title="No pending tasks">
          You have no unfinished assigned onboarding tasks.
        </EmptyState>
      ) : (
        <div className="checklist">
          {query.data.map((task) => (
            <TaskCard
              key={`${task.id}-${task.version}`}
              task={task}
              tenantId={tenantId}
              permissions={permissions}
              changed={() => query.refetch()}
            />
          ))}
        </div>
      )}
    </>
  );
}
function TaskCard({
  task: t,
  tenantId,
  permissions,
  locked = false,
  changed,
}: {
  task: Task;
  tenantId: string;
  permissions: Set<string>;
  locked?: boolean;
  changed: () => unknown;
}) {
  const [comments, setComments] = useState("");
  const [ack, setAck] = useState(false);
  const cache = useQueryClient();
  const change = useMutation({
    mutationFn: (action: string) =>
      writeApi<Task>(`${base(tenantId)}/onboarding/tasks/${t.id}/actions`, {
        action,
        comments: comments || null,
        acknowledged: ack,
        version: t.version,
      }),
    onSuccess: async () => {
      await cache.invalidateQueries({
        queryKey: ["onboarding-detail", tenantId, t.instanceId],
      });
      await cache.invalidateQueries({ queryKey: ["onboarding", tenantId] });
      await cache.invalidateQueries({ queryKey: ["ess-dashboard", tenantId] });
      await cache.invalidateQueries({ queryKey: ["notifications", tenantId] });
      changed();
    },
  });
  const unfinished = ["NOT_STARTED", "IN_PROGRESS", "REJECTED"].includes(
    t.status,
  );
  const ownerAllowed =
    t.mine &&
    (t.ownerType === "EMPLOYEE"
      ? permissions.has("ess.onboarding.task.update")
      : permissions.has("onboarding.task.update"));
  const reviewAllowed =
    !t.mine &&
    permissions.has("onboarding.task.verify") &&
    t.status === "PENDING_VERIFICATION";
  return (
    <article className="panel task-card">
      <div className="task-heading">
        <div>
          <span className="section-kicker">
            {t.mandatory ? "REQUIRED" : "OPTIONAL"} ·{" "}
            {t.ownerType.toLowerCase().replaceAll("_", " ")}
          </span>
          <h2>{t.title}</h2>
        </div>
        <Status value={t.status} />
      </div>
      {t.description && <p>{t.description}</p>}
      <div className="task-meta">
        <span>Due {formatDate(t.dueDate)}</span>
        {t.verificationRequired && <span>HR verification required</span>}
        {t.acknowledgedAt && <span>Acknowledged</span>}
      </div>
      {!locked && ((ownerAllowed && unfinished) || reviewAllowed) && (
        <>
          <label className="form-field">
            <span>Comments{reviewAllowed ? " (required to reject)" : ""}</span>
            <textarea
              maxLength={1000}
              value={comments}
              onChange={(e) => setComments(e.target.value)}
            />
          </label>
          {t.acknowledgementRequired && ownerAllowed && unfinished && (
            <label className="check-label">
              <input
                type="checkbox"
                checked={ack}
                onChange={(e) => setAck(e.target.checked)}
              />
              I acknowledge completion of the stated requirement.
            </label>
          )}
          <div className="button-row">
            {ownerAllowed && unfinished && (
              <>
                {['NOT_STARTED','REJECTED'].includes(t.status)&&<button className="secondary" disabled={change.isPending} onClick={()=>change.mutate('START')}>Start task</button>}
                <button
                  className="primary"
                  disabled={
                    change.isPending || (t.acknowledgementRequired && !ack)
                  }
                  onClick={() =>
                    change.mutate(
                      t.verificationRequired ? "SUBMIT" : "COMPLETE",
                    )
                  }
                >
                  {t.verificationRequired
                    ? "Submit for verification"
                    : "Complete task"}
                </button>
                {!t.mandatory && (
                  <button
                    className="secondary"
                    disabled={change.isPending}
                    onClick={() => change.mutate("SKIP")}
                  >
                    Skip optional task
                  </button>
                )}
              </>
            )}
            {reviewAllowed && (
              <>
                <button
                  className="primary"
                  disabled={change.isPending}
                  onClick={() => change.mutate("VERIFY")}
                >
                  Verify completion
                </button>
                <button
                  className="secondary"
                  disabled={change.isPending || !comments.trim()}
                  onClick={() => change.mutate("REJECT")}
                >
                  Reject submission
                </button>
              </>
            )}
          </div>
        </>
      )}
      {change.error && <ErrorState error={change.error} />}
    </article>
  );
}
export function Progress({ value }: { value: number }) {
  return (
    <div className="progress-row">
      <progress max={100} value={value} aria-label={`${value}% complete`} />
      <span>{value}%</span>
    </div>
  );
}

const newTask = (): TaskInput => ({
  title: "",
  description: "",
  category: "GENERAL",
  ownerType: "EMPLOYEE",
  specificMembershipId: null,
  mandatory: true,
  verificationRequired: false,
  acknowledgementRequired: false,
  dueAnchor: "START_DATE",
  dueOffsetDays: 0,
});
export function OnboardingTemplates({ tenantId }: PeopleProps) {
  const templates = useQuery({
    queryKey: ["onboarding-templates", tenantId],
    queryFn: () => api<Template[]>(`${base(tenantId)}/onboarding/templates`),
  });
  const members = useQuery({
    queryKey: ["membership-directory", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const masters = useMasters(tenantId);
  const statusChange=useMutation({mutationFn:(template:Template)=>writeApi<Template>(`${base(tenantId)}/onboarding/templates/${template.id}/status`,{status:template.status==='ACTIVE'?'INACTIVE':'ACTIVE',expectedVersion:template.version},'PATCH'),onSuccess:()=>{templates.refetch();}});
  const [editing, setEditing] = useState<Template | null | undefined>();
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [tasks, setTasks] = useState<TaskInput[]>([]);
  const [scope, setScope] = useState<Record<string, string>>({});
  function open(template: Template | null) {
    setEditing(template);
    setCode(template?.code ?? "");
    setName(template?.name ?? "");
    setDescription(template?.description ?? "");
    setTasks(template ? template.tasks.map((t) => ({ ...t })) : [newTask()]);
    setScope(
      Object.fromEntries(
        [
          "legalEntityId",
          "branchId",
          "departmentId",
          "employeeCategoryId",
          "employmentTypeId",
        ].map((k) => [k, String(template?.[k as keyof Template] ?? "")]),
      ),
    );
    save.reset();
  }
  const save = useMutation({
    mutationFn: () =>
      writeApi<Template>(
        `${base(tenantId)}/onboarding/templates${editing ? `/${editing.id}/versions` : ""}`,
        {
          code,
          name,
          description,
          expectedVersion: editing?.version ?? 0,
          tasks,
          ...Object.fromEntries(
            Object.entries(scope).map(([key, value]) => [key, value || null]),
          ),
        },
      ),
    onSuccess: () => {
      setEditing(undefined);
      templates.refetch();
    },
  });
  const patch = (index: number, value: Partial<TaskInput>) =>
    setTasks(
      tasks.map((task, i) => (i === index ? { ...task, ...value } : task)),
    );
  return (
    <>
      <Link className="back-link" to="/onboarding">
        Back to onboarding
      </Link>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ONBOARDING CONFIGURATION</div>
          <h1>Checklist templates</h1>
          <p className="intro">
            Published versions stay fixed for existing onboarding assignments.
          </p>
        </div>
        <button className="primary" onClick={() => open(null)}>
          Create template
        </button>
      </div>
      {editing !== undefined && (
        <form
          className="panel form-panel"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate();
          }}
        >
          <h2>
            {editing
              ? `Publish version ${editing.version + 1}`
              : "New checklist template"}
          </h2>
          <div className="form-grid">
            <Field label="Template code">
              <input
                required
                disabled={!!editing}
                pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
                maxLength={40}
                value={code}
                onChange={(e) => setCode(e.target.value.toUpperCase())}
              />
            </Field>
            <Field label="Template name">
              <input
                required
                maxLength={200}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Description">
              <textarea
                maxLength={1000}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </Field>
            {(
              [
                "legalEntityId",
                "branchId",
                "departmentId",
                "employeeCategoryId",
                "employmentTypeId",
              ] as const
            ).map((key, i) => {
              const kinds = [
                "legal-entities",
                "branches",
                "departments",
                "employee-categories",
                "employment-types",
              ] as const;
              return (
                <Field
                  key={key}
                  label={
                    [
                      "Legal entity (optional)",
                      "Branch (optional)",
                      "Department (optional)",
                      "Employee category (optional)",
                      "Employment type (optional)",
                    ][i]
                  }
                >
                  <select
                    value={scope[key] ?? ""}
                    onChange={(e) =>
                      setScope({ ...scope, [key]: e.target.value })
                    }
                  >
                    <option value="">All applicable employees</option>
                    {masters.data?.[kinds[i]].map((m) => (
                      <option key={m.id} value={m.id}>
                        {m.name}
                      </option>
                    ))}
                  </select>
                </Field>
              );
            })}
          </div>
          <h3>Checklist tasks</h3>
          {tasks.map((task, index) => (
            <div className="task-definition" key={index}>
              <div className="button-row">
                <strong>Task {index + 1}</strong>
                <button
                  type="button"
                  className="text-button"
                  disabled={!index}
                  onClick={() => {
                    const next = [...tasks];
                    [next[index - 1], next[index]] = [
                      next[index],
                      next[index - 1],
                    ];
                    setTasks(next);
                  }}
                >
                  Move up
                </button>
                <button
                  type="button"
                  className="text-button"
                  disabled={tasks.length === 1}
                  onClick={() => setTasks(tasks.filter((_, i) => i !== index))}
                >
                  Remove
                </button>
              </div>
              <div className="form-grid">
                <Field label="Task title">
                  <input
                    required
                    maxLength={200}
                    value={task.title}
                    onChange={(e) => patch(index, { title: e.target.value })}
                  />
                </Field>
                <Field label="Task description">
                  <textarea
                    maxLength={1000}
                    value={task.description}
                    onChange={(e) =>
                      patch(index, { description: e.target.value })
                    }
                  />
                </Field>
                <Field label="Category">
                  <select
                    value={task.category}
                    onChange={(e) => patch(index, { category: e.target.value })}
                  >
                    {[
                      "GENERAL",
                      "ACKNOWLEDGEMENT",
                      "ORIENTATION",
                      "IT",
                      "HR",
                    ].map((s) => (
                      <option key={s}>{s}</option>
                    ))}
                  </select>
                </Field>
                <Field label="Task owner">
                  <select
                    value={task.ownerType}
                    onChange={(e) =>
                      patch(index, {
                        ownerType: e.target.value,
                        specificMembershipId: null,
                      })
                    }
                  >
                    {[
                      "EMPLOYEE",
                      "HR",
                      "REPORTING_MANAGER",
                      "SPECIFIC_USER",
                    ].map((s) => (
                      <option key={s}>{s}</option>
                    ))}
                  </select>
                </Field>
                {task.ownerType === "SPECIFIC_USER" && (
                  <Field label="Authorized user">
                    <select
                      required
                      value={task.specificMembershipId ?? ""}
                      onChange={(e) =>
                        patch(index, {
                          specificMembershipId: e.target.value || null,
                        })
                      }
                    >
                      <option value="">Select user</option>
                      {members.data?.map((m) => (
                        <option key={m.id} value={m.id}>
                          {m.name}
                        </option>
                      ))}
                    </select>
                  </Field>
                )}
                <Field label="Due date anchor">
                  <select
                    value={task.dueAnchor}
                    onChange={(e) =>
                      patch(index, { dueAnchor: e.target.value })
                    }
                  >
                    <option value="START_DATE">Onboarding start date</option>
                    <option value="JOINING_DATE">Employee joining date</option>
                  </select>
                </Field>
                <Field label="Days after anchor (negative means before)">
                  <input
                    required
                    type="number"
                    min={-365}
                    max={365}
                    value={task.dueOffsetDays}
                    onChange={(e) =>
                      patch(index, { dueOffsetDays: Number(e.target.value) })
                    }
                  />
                </Field>
              </div>
              {(
                [
                  "mandatory",
                  "verificationRequired",
                  "acknowledgementRequired",
                ] as const
              ).map((key, i) => (
                <label className="check-label" key={key}>
                  <input
                    type="checkbox"
                    checked={task[key]}
                    onChange={(e) => patch(index, { [key]: e.target.checked })}
                  />
                  {
                    [
                      "Required task",
                      "Requires separate HR verification",
                      "Requires owner acknowledgement",
                    ][i]
                  }
                </label>
              ))}
            </div>
          ))}
          <button
            type="button"
            className="secondary"
            disabled={tasks.length >= 100}
            onClick={() => setTasks([...tasks, newTask()])}
          >
            Add checklist task
          </button>
          <div className="notice">
            Document-dependent checklist requirements will be available after
            shared document verification is implemented. This template supports
            manual work, acknowledgement and authorized HR verification.
          </div>
          {(save.error || masters.error || members.error) && (
            <ErrorState
              error={(save.error ?? masters.error ?? members.error)!}
            />
          )}
          <div className="form-actions">
            <button
              type="button"
              className="secondary"
              onClick={() => setEditing(undefined)}
            >
              Cancel
            </button>
            <button className="primary" disabled={save.isPending}>
              Publish checklist version
            </button>
          </div>
        </form>
      )}
      <section className="panel">
        {statusChange.error&&<ErrorState error={statusChange.error}/>} 
        {templates.isPending ? (
          <Loading />
        ) : templates.error ? (
          <ErrorState error={templates.error} />
        ) : !templates.data.length ? (
          <EmptyState title="No published checklist templates">
            Create your first reusable joining checklist.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Template</th>
                  <th>Version</th>
                  <th>Tasks</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {templates.data.map((t) => (
                  <tr key={t.id}>
                    <td>{t.code}</td>
                    <td>{t.name}</td>
                    <td>{t.version}</td>
                    <td>{t.tasks.length}</td>
                    <td><Status value={t.status}/></td>
                    <td>
                      <button className="text-button" onClick={() => open(t)}>
                        Publish next version
                      </button>
                      <button className="text-button" disabled={statusChange.isPending} onClick={()=>statusChange.mutate(t)}>{t.status==='ACTIVE'?'Deactivate':'Reactivate'}</button>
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
