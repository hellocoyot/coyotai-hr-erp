import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate, useMasters } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Route } from "../time/Approvals";
import type { Member } from "../operations/types";
import {
  Text,
  Select,
  Pager,
  DefinitionOptions,
  endpoint,
  useDefinitions,
  val,
} from "./shared";
import type { Requisition, Job, Page } from "./types";
type Event = { action: string; reason: string; created_at: string };
export function ManpowerRequests({ tenantId, permissions }: PeopleProps) {
  const [historyPage, setHistoryPage] = useState(0);
  const [page, setPage] = useState(0),
    [editing, setEditing] = useState<Requisition | null | undefined>(),
    [selected, setSelected] = useState<Requisition>();
  const list = useQuery({
    queryKey: ["requisitions", tenantId, page],
    queryFn: () =>
      api<Page<Requisition>>(
        `${endpoint(tenantId)}/manpower-requests?page=${page}`,
      ),
  });
  const history = useQuery({
    staleTime: 0,
    queryKey: [
      "requisition-history",
      tenantId,
      selected?.id,
      selected?.version,
      historyPage,
    ],
    queryFn: () =>
      api<Page<Event>>(
        `${endpoint(tenantId)}/manpower-requests/${selected!.id}/history-page?page=${historyPage}`,
      ),
    enabled: !!selected,
  });
  const submit = useMutation({
    mutationFn: ({ r, reason }: { r: Requisition; reason: string }) =>
      writeApi(`${endpoint(tenantId)}/manpower-requests/${r.id}/submit`, {
        version: r.version,
        reason,
      }),
    onSuccess: () => {
      setSelected(undefined);
      void list.refetch();
    },
  });
  const capacity = useQuery({
    staleTime: 0,
    queryKey: [
      "requisition-capacity",
      tenantId,
      selected?.id,
      selected?.version,
    ],
    queryFn: () =>
      api<{
        requestedPositions: number;
        approvedPositions: number;
        allocatedPositions: number;
        filledPositions: number;
        unallocatedPositions: number;
        remainingPositions: number;
      }>(`${endpoint(tenantId)}/manpower-requests/${selected!.id}/capacity`),
    enabled:
      !!selected &&
      permissions.has("recruitment.job.view") &&
      permissions.has("recruitment.candidate.view"),
  });
  const administer = useMutation({
    mutationFn: (f: FormData) => {
      const action = val(f, "action");
      return writeApi(
        `${endpoint(tenantId)}/manpower-requests/${selected!.id}/${action === "capacity" ? "capacity" : "status"}`,
        {
          version: selected!.version,
          reason: val(f, "reason"),
          ...(action === "capacity"
            ? { positions: Number(val(f, "positions")) }
            : { status: action }),
        },
      );
    },
    onSuccess: () => {
      setSelected(undefined);
      void list.refetch();
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">RECRUITMENT PLANNING</div>
          <h1>Manpower requests</h1>
          <p className="intro">
            Approve staffing capacity before creating vacancies.
          </p>
        </div>
        {permissions.has("recruitment.requisition.create") && (
          <button className="primary" onClick={() => setEditing(null)}>
            New manpower request
          </button>
        )}
      </div>
      {editing !== undefined && (
        <RequestForm
          key={`${editing?.id ?? "new"}-${editing?.version ?? 0}`}
          tenantId={tenantId}
          permissions={permissions}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void list.refetch();
          }}
        />
      )}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.items.length ? (
        <EmptyState title="No manpower requests">
          Create a draft and submit it to the configured independent approver.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Request</th>
                  <th>Positions / allocated</th>
                  <th>Expected joining</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((r) => (
                  <tr key={r.id}>
                    <td>
                      {r.title}
                      <small>{r.code}</small>
                    </td>
                    <td>
                      {r.positions} / {r.assignedPositions}
                    </td>
                    <td>{formatDate(r.expectedJoiningDate)}</td>
                    <td>
                      <Status value={r.status} />
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => {
                          setHistoryPage(0);
                          setSelected(r);
                          submit.reset();
                          administer.reset();
                        }}
                      >
                        Review & history
                      </button>
                      {r.status === "DRAFT" &&
                        permissions.has("recruitment.requisition.manage") && (
                          <button
                            className="text-button"
                            onClick={() => setEditing(r)}
                          >
                            Edit draft
                          </button>
                        )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </section>
      )}
      {selected && (
        <section className="panel">
          <div className="panel-heading">
            <h2>{selected.title}</h2>
            <button
              className="text-button"
              onClick={() => setSelected(undefined)}
            >
              Close details
            </button>
          </div>
          <p>{selected.description}</p>
          <p>
            Qualifications: {selected.qualifications} · Experience:{" "}
            {selected.experienceMonths} months
          </p>
          {selected.budget && (
            <p>
              Authorized budget: {selected.budget.minimum.toFixed(2)}–
              {selected.budget.maximum.toFixed(2)} {selected.budget.currency}
            </p>
          )}
          {selected.status === "DRAFT" &&
            permissions.has("recruitment.requisition.manage") && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  submit.mutate({
                    r: selected,
                    reason: val(new FormData(e.currentTarget), "reason"),
                  });
                }}
              >
                <Text name="reason" label="Submission reason *" />
                {submit.error && <ErrorState error={submit.error} />}
                <button className="primary" disabled={submit.isPending}>
                  Submit for approval
                </button>
              </form>
            )}
          {selected.workflowId && (
            <p>
              <Link to="/approvals">Open approval inbox</Link>
            </p>
          )}
          {capacity.data && (
            <p>
              Requested: {capacity.data.requestedPositions} · Approved:{" "}
              {capacity.data.approvedPositions} · Allocated:{" "}
              {capacity.data.allocatedPositions} · Filled:{" "}
              {capacity.data.filledPositions} · Remaining to hire:{" "}
              {capacity.data.remainingPositions} · Unallocated:{" "}
              {capacity.data.unallocatedPositions}
            </p>
          )}
          {capacity.error && <ErrorState error={capacity.error} />}
          {permissions.has("recruitment.requisition.manage") &&
            !["CANCELLED", "CLOSED"].includes(selected.status) && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  administer.mutate(new FormData(e.currentTarget));
                }}
              >
                <h3>Requisition administration</h3>
                <Select name="action" label="Administration action *">
                  <option value="CANCELLED">
                    {selected.status === "PENDING_APPROVAL"
                      ? "Withdraw my pending request"
                      : "Cancel request"}
                  </option>
                  {selected.status === "APPROVED" &&
                    permissions.has("recruitment.requisition.approve") && (
                      <>
                        <option value="CLOSED">
                          Close fully filled request
                        </option>
                        <option value="capacity">
                          Reduce unused approved capacity
                        </option>
                      </>
                    )}
                </Select>
                <Text
                  name="positions"
                  label="Positions (capacity reduction only)"
                  type="number"
                  initial={selected.positions}
                  required={false}
                />
                <Text name="reason" label="Administration reason *" />
                <p className="form-hint">
                  Cancellation cannot remove active hiring obligations. New
                  positions require independent approval through a new request.
                </p>
                {administer.error && <ErrorState error={administer.error} />}
                <button className="primary" disabled={administer.isPending}>
                  Apply requisition action
                </button>
              </form>
            )}
          <h3>Activity history</h3>
          {history.error && <ErrorState error={history.error} />}
          {history.data?.items.map((e, i) => (
            <p key={i}>
              <strong>{e.action.replaceAll("_", " ")}</strong> · {e.reason}
              <small>{new Date(e.created_at).toLocaleString()}</small>
            </p>
          ))}
          {history.data && (
            <Pager
              page={historyPage}
              size={25}
              total={history.data.total}
              change={setHistoryPage}
            />
          )}
        </section>
      )}
    </>
  );
}
function RequestForm({
  tenantId,
  permissions,
  prior,
  done,
}: PeopleProps & { prior: Requisition | null; done: () => void }) {
  const masters = useMasters(tenantId),
    definitions = useDefinitions(tenantId);
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
  });
  const [entity, setEntity] = useState(prior?.legalEntityId ?? ""),
    [reasonId, setReasonId] = useState(prior?.hiringReasonVersionId ?? "");
  const [key] = useState(() => crypto.randomUUID());
  const needsReplacement = definitions.data?.find(
    (d) => d.versionId === reasonId,
  )?.configuration.hiringReason?.replacementRequired;
  const employees = useQuery({
    queryKey: ["recruitment-replacements", tenantId],
    queryFn: () =>
      api<{
        items: { id: string; displayName: string; employeeCode: string }[];
      }>(`${base(tenantId)}/employees?size=100`),
    enabled: !!needsReplacement && permissions.has("employee.profile.view"),
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/manpower-requests${prior ? `/${prior.id}` : ""}`,
        {
          requestKey: key,
          code: val(f, "code"),
          title: val(f, "title"),
          legalEntityId: entity,
          branchId: val(f, "branch"),
          departmentId: val(f, "department"),
          designationId: val(f, "designation"),
          jobGradeId: val(f, "grade") || null,
          employmentTypeId: val(f, "type"),
          positions: Number(val(f, "positions")),
          hiringReasonVersionId: reasonId,
          replacementEmployeeId: needsReplacement
            ? val(f, "replacement")
            : null,
          expectedJoiningDate: val(f, "joining"),
          description: val(f, "description"),
          qualifications: val(f, "qualifications"),
          experienceMonths: Number(val(f, "experience")),
          remarks: val(f, "remarks"),
          approvalRouteVersionId: val(f, "route"),
          budget:
            val(f, "minimum") || val(f, "maximum")
              ? {
                  minimum: val(f, "minimum") || null,
                  maximum: val(f, "maximum") || null,
                  currency: val(f, "currency"),
                }
              : null,
          version: prior?.version ?? 0,
        },
        prior ? "PATCH" : "POST",
      ),
    onSuccess: done,
  });
  if (masters.isPending || definitions.isPending || routes.isPending)
    return (
      <section className="panel">
        <Loading>Loading request options…</Loading>
        <button className="secondary" onClick={done}>
          Cancel
        </button>
      </section>
    );
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>{prior ? "Edit manpower draft" : "New manpower draft"}</h2>
      <h3>Position and organization</h3>
      <div className="form-grid">
        <Text
          name="code"
          label="Request code *"
          initial={prior?.code}
          readOnly={!!prior}
        />
        <Text name="title" label="Request title *" initial={prior?.title} />
        <Field label="Legal entity *">
          <select
            required
            value={entity}
            onChange={(e) => setEntity(e.target.value)}
          >
            <option value="">Choose legal entity</option>
            {masters.data?.["legal-entities"].map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </Field>
        <Select name="branch" label="Branch *" initial={prior?.branchId}>
          {masters.data?.branches
            .filter((m) => m.details.legal_entity_id === entity)
            .map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
        </Select>
        <Select
          name="department"
          label="Department *"
          initial={prior?.departmentId}
        >
          {masters.data?.departments.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Select
          name="designation"
          label="Designation *"
          initial={prior?.designationId}
        >
          {masters.data?.designations.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Select
          name="grade"
          label="Job grade"
          initial={prior?.jobGradeId}
          required={false}
        >
          {masters.data?.["job-grades"].map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Select
          name="type"
          label="Employment type *"
          initial={prior?.employmentTypeId}
        >
          {masters.data?.["employment-types"].map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Text
          name="positions"
          label="Required positions *"
          type="number"
          initial={prior?.positions ?? 1}
        />
        <Text
          name="joining"
          label="Expected joining date *"
          type="date"
          initial={prior?.expectedJoiningDate}
        />
      </div>
      <h3>Hiring reason and requirements</h3>
      <div className="form-grid">
        <Field label="Hiring reason *">
          <select
            required
            value={reasonId}
            onChange={(e) => setReasonId(e.target.value)}
          >
            <option value="">Choose reason</option>
            <DefinitionOptions
              definitions={definitions.data}
              kind="HIRING_REASON"
            />
          </select>
        </Field>
        {needsReplacement && (
          <Select
            name="replacement"
            label="Replacement employee *"
            initial={prior?.replacementEmployeeId}
          >
            {employees.data?.items.map((e) => (
              <option key={e.id} value={e.id}>
                {e.displayName} · {e.employeeCode}
              </option>
            ))}
          </Select>
        )}
        <Text
          name="qualifications"
          label="Required qualifications *"
          initial={prior?.qualifications}
        />
        <Text
          name="experience"
          label="Required experience (months) *"
          type="number"
          initial={prior?.experienceMonths ?? 0}
        />
        <Text
          name="remarks"
          label="Remarks"
          initial={prior?.remarks}
          required={false}
        />
        <Select
          name="route"
          label="Approval route *"
          initial={prior?.approvalRouteVersionId}
        >
          {routes.data
            ?.filter((r) => r.domain === "RECRUITMENT_REQUISITION")
            .map((r) => (
              <option key={r.versionId} value={r.versionId}>
                {r.name} v{r.version}
              </option>
            ))}
        </Select>
      </div>
      <Field label="Job description *">
        <textarea
          required
          name="description"
          maxLength={10000}
          defaultValue={prior?.description}
        />
      </Field>
      {permissions.has("recruitment.compensation.manage") &&
        permissions.has("recruitment.compensation.view") && (
          <>
            <h3>Optional confidential budget</h3>
            <div className="form-grid">
              <Text
                name="minimum"
                label="Minimum amount"
                type="number"
                initial={prior?.budget?.minimum}
                required={false}
              />
              <Text
                name="maximum"
                label="Maximum amount"
                type="number"
                initial={prior?.budget?.maximum}
                required={false}
              />
              <Text
                name="currency"
                label="Budget currency"
                initial={prior?.budget?.currency ?? "INR"}
                required={false}
              />
            </div>
          </>
        )}
      {needsReplacement && !permissions.has("employee.profile.view") && (
        <p>Replacement requests require permission to select an employee.</p>
      )}
      {[
        masters.error,
        definitions.error,
        routes.error,
        employees.error,
        save.error,
      ].map((error, i) => error && <ErrorState key={i} error={error} />)}
      <div className="button-row">
        <button
          className="primary"
          disabled={
            save.isPending ||
            (!!needsReplacement && !permissions.has("employee.profile.view"))
          }
        >
          Save draft
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
export function JobOpenings({ tenantId, permissions }: PeopleProps) {
  const [editing, setEditing] = useState<Job>();
  const [historyPage, setHistoryPage] = useState(0);
  const [page, setPage] = useState(0),
    [creating, setCreating] = useState(false),
    [selected, setSelected] = useState<Job>();
  const list = useQuery({
    queryKey: ["recruitment-jobs", tenantId, page],
    staleTime: 0,
    queryFn: () =>
      api<Page<Job>>(`${endpoint(tenantId)}/job-openings?page=${page}`),
  });
  const history = useQuery({
    queryKey: [
      "job-history",
      tenantId,
      selected?.id,
      selected?.version,
      historyPage,
    ],
    queryFn: () =>
      api<Page<Event>>(
        `${endpoint(tenantId)}/job-openings/${selected!.id}/history-page?page=${historyPage}`,
      ),
    enabled: !!selected,
  });
  const status = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/job-openings/${selected!.id}/status`, {
        version: selected!.version,
        status: val(f, "status"),
        reason: val(f, "reason"),
      }),
    onSuccess: () => {
      setSelected(undefined);
      void list.refetch();
    },
  });
  const capacity = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/job-openings/${selected!.id}/capacity`, {
        version: selected!.version,
        positions: Number(val(f, "positions")),
        reason: val(f, "reason"),
      }),
    onSuccess: () => {
      setSelected(undefined);
      void list.refetch();
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">APPROVED VACANCIES</div>
          <h1>Job openings</h1>
          <p className="intro">
            Every vacancy reserves positions from an approved manpower request.
          </p>
        </div>
        {permissions.has("recruitment.job.manage") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Create job opening
          </button>
        )}
      </div>
      {creating && (
        <JobForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void list.refetch();
          }}
        />
      )}
      {editing && (
        <JobForm
          key={editing.id}
          tenantId={tenantId}
          existing={editing}
          done={() => {
            setEditing(undefined);
            void list.refetch();
          }}
        />
      )}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.items.length ? (
        <EmptyState title="No vacancies">
          Approve manpower before creating a job opening.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Job</th>
                  <th>Positions / filled / reserved</th>
                  <th>Accepting applications</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((j) => (
                  <tr key={j.id}>
                    <td>
                      {j.title}
                      <small>{j.code}</small>
                    </td>
                    <td>
                      {j.positions} / {j.filledPositions} /{" "}
                      {j.reservedPositions}
                    </td>
                    <td>
                      {formatDate(j.openingDate)} — {formatDate(j.closingDate)}
                    </td>
                    <td>
                      <Status value={j.status} />
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => {
                          setHistoryPage(0);
                          setSelected(j);
                          status.reset();
                          capacity.reset();
                        }}
                      >
                        Vacancy details & history
                      </button>
                      {permissions.has("recruitment.job.manage") &&
                        j.status !== "CANCELLED" && (
                          <button
                            className="text-button"
                            onClick={() => {
                              setHistoryPage(0);
                              status.reset();
                              capacity.reset();
                              setSelected(j);
                            }}
                          >
                            Change status
                          </button>
                        )}
                      {j.status === "DRAFT" &&
                        permissions.has("recruitment.job.manage") && (
                          <button
                            className="text-button"
                            onClick={() => setEditing(j)}
                          >
                            Edit vacancy draft
                          </button>
                        )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </section>
      )}
      {selected &&
        selected.status !== "CANCELLED" &&
        permissions.has("recruitment.job.manage") && (
          <form
            className="panel"
            onSubmit={(e) => {
              e.preventDefault();
              status.mutate(new FormData(e.currentTarget));
            }}
          >
            <h2>Update {selected.title}</h2>
            <Select name="status" label="New status *">
              {(selected.status === "DRAFT"
                ? ["OPEN", "CANCELLED"]
                : selected.status === "OPEN"
                  ? ["ON_HOLD", "CLOSED", "CANCELLED"]
                  : selected.status === "CLOSED"
                    ? ["OPEN"]
                    : ["OPEN", "CLOSED", "CANCELLED"]
              ).map((s) => (
                <option key={s}>{s}</option>
              ))}
            </Select>
            <Text name="reason" label="Status reason *" />
            {status.error && <ErrorState error={status.error} />}
            <div className="button-row">
              <button className="primary" disabled={status.isPending}>
                Save status
              </button>
              <button
                className="secondary"
                type="button"
                onClick={() => setSelected(undefined)}
              >
                Cancel
              </button>
            </div>
          </form>
        )}
      {selected &&
        permissions.has("recruitment.job.manage") &&
        ["DRAFT", "OPEN", "ON_HOLD"].includes(selected.status) && (
          <form
            className="panel"
            onSubmit={(e) => {
              e.preventDefault();
              capacity.mutate(new FormData(e.currentTarget));
            }}
          >
            <h2>Adjust vacancy capacity</h2>
            <Text
              name="positions"
              label="Vacancy positions *"
              type="number"
              initial={selected.positions}
            />
            <Text name="reason" label="Capacity change reason *" />
            <p>
              Approved manpower limits, existing hires and active offers are
              preserved.
            </p>
            {capacity.error && <ErrorState error={capacity.error} />}
            <button className="primary" disabled={capacity.isPending}>
              Save capacity
            </button>
          </form>
        )}
      {selected && (
        <section className="panel">
          <div className="panel-heading">
            <h2>{selected.code} activity history</h2>
            <button
              className="text-button"
              onClick={() => setSelected(undefined)}
            >
              Close vacancy details
            </button>
          </div>
          <p>{selected.description}</p>
          <p>
            Skills: {selected.skills} · Filled: {selected.filledPositions} ·
            Reserved: {selected.reservedPositions} · Unreserved positions:{" "}
            {selected.positions -
              selected.filledPositions -
              selected.reservedPositions}
          </p>
          {history.error && <ErrorState error={history.error} />}{" "}
          {history.data?.items.map((h, i) => (
            <p key={i}>
              <strong>{h.action.replaceAll("_", " ")}</strong> · {h.reason}
              <small>{new Date(h.created_at).toLocaleString()}</small>
            </p>
          ))}
          {history.data && (
            <Pager
              page={historyPage}
              size={25}
              total={history.data.total}
              change={setHistoryPage}
            />
          )}
        </section>
      )}
    </>
  );
}
function JobForm({
  tenantId,
  done,
  existing,
}: {
  tenantId: string;
  done: () => void;
  existing?: Job;
}) {
  const masters = useMasters(tenantId),
    definitions = useDefinitions(tenantId);
  const [request, setRequest] = useState(existing?.requisitionId ?? ""),
    [key] = useState(() => crypto.randomUUID());
  const requests = useQuery({
    queryKey: ["recruitment-approved-requests", tenantId],
    queryFn: () =>
      api<Page<Requisition>>(
        `${endpoint(tenantId)}/manpower-requests?size=100`,
      ),
  });
  const members = useQuery({
    queryKey: ["members", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const prior = requests.data?.items.find((r) => r.id === request);
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/job-openings${existing ? `/${existing.id}` : ""}`,
        {
          ...(existing
            ? { version: existing.version, reason: val(f, "reason") }
            : {
                requestKey: key,
                code: val(f, "code"),
                requisitionId: request,
                positions: Number(val(f, "positions")),
              }),
          title: val(f, "title"),
          workLocationId: val(f, "location"),
          openingDate: val(f, "opening"),
          closingDate: val(f, "closing"),
          pipelineVersionId: val(f, "pipeline"),
          recruiterId: val(f, "recruiter"),
          hiringManagerId: val(f, "manager"),
          description: val(f, "description"),
          skills: val(f, "skills"),
        },
        existing ? "PATCH" : "POST",
      ),
    onSuccess: done,
  });
  if (
    masters.isPending ||
    definitions.isPending ||
    requests.isPending ||
    members.isPending
  )
    return <Loading />;
  const lookupError =
    masters.error || definitions.error || requests.error || members.error;
  if (lookupError) return <ErrorState error={lookupError} />;
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>{existing ? "Edit vacancy draft" : "New job opening"}</h2>
      <div className="form-grid">
        <Text
          name="code"
          label="Job code *"
          initial={existing?.code}
          readOnly={!!existing}
        />
        <Text name="title" label="Job title *" initial={existing?.title} />
        <Field label="Approved manpower request *">
          <select
            required
            value={request}
            disabled={!!existing}
            onChange={(e) => setRequest(e.target.value)}
          >
            <option value="">Choose approved request</option>
            {requests.data?.items
              .filter(
                (r) =>
                  r.status === "APPROVED" &&
                  (r.id === existing?.requisitionId ||
                    r.assignedPositions < r.positions),
              )
              .map((r) => (
                <option key={r.id} value={r.id}>
                  {r.code} · {r.title} · {r.positions - r.assignedPositions}{" "}
                  remaining
                </option>
              ))}
          </select>
        </Field>
        <Select
          name="location"
          label="Work location *"
          initial={existing?.workLocationId}
        >
          {masters.data?.["work-locations"]
            .filter(
              (m) =>
                m.details.branch_id === (existing?.branchId ?? prior?.branchId),
            )
            .map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
        </Select>
        <Text
          name="positions"
          label="Positions *"
          type="number"
          initial={existing?.positions ?? 1}
          readOnly={!!existing}
        />
        <Text
          name="opening"
          label="Opening date *"
          type="date"
          initial={existing?.openingDate}
        />
        <Text
          name="closing"
          label="Closing date *"
          type="date"
          initial={existing?.closingDate}
        />
        <Select
          name="pipeline"
          label="Pipeline version *"
          initial={existing?.pipelineVersionId}
        >
          <DefinitionOptions definitions={definitions.data} kind="PIPELINE" />
        </Select>
        <Select
          name="recruiter"
          label="Assigned recruiter *"
          initial={existing?.recruiterId}
        >
          {members.data?.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Select
          name="manager"
          label="Hiring manager *"
          initial={existing?.hiringManagerId}
        >
          {members.data?.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Text
          name="skills"
          label="Required skills"
          required={false}
          initial={existing?.skills}
        />
        {existing && <Text name="reason" label="Draft edit reason *" />}
      </div>
      <Field label="Job description *">
        <textarea
          name="description"
          required
          maxLength={10000}
          defaultValue={existing?.description}
        />
      </Field>
      <p className="form-hint">
        Organization and employment details come from the approved request. The
        recruiter must have candidate-management permission. Request lookup
        currently includes the latest 100 records.
      </p>
      {[
        masters.error,
        definitions.error,
        requests.error,
        members.error,
        save.error,
      ].map((error, i) => error && <ErrorState key={i} error={error} />)}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          {existing ? "Save vacancy draft" : "Create draft vacancy"}
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
