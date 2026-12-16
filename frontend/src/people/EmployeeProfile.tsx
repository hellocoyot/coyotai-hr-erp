import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useParams, useLocation } from "react-router-dom";
import { api, writeApi } from "../api";
import { ErrorState, Loading, Status } from "../components";
import { employeeBase, useMasters, formatDate } from "./api";
import { EmployeeIdentityHeader } from "./EmployeePresentation";
import { EmployeeAccounts } from "../operations/EmployeeAccounts";
import { EmployeeCustomFields } from "../admin/EmployeeCustomFields";
import {
  BasicFields,
  PersonalFields,
  EmploymentFields,
  ContactFields,
  Field,
} from "./EmployeeForms";
import {
  emptyEmployment,
  emptyPersonal,
  type Basic,
  type Employee,
  type Employment,
  type History,
  type Page,
  type PeopleProps,
  type PersonalView,
} from "./types";

type Edit = "basic" | "personal" | "employment" | "record" | null;
export function EmployeeProfile({ tenantId, permissions }: PeopleProps) {
  const { id = "" } = useParams();
  const location = useLocation();
  const directorySearch =
    (location.state as { directorySearch?: string } | null)?.directorySearch ??
    "";
  const cache = useQueryClient();
  const [tab, setTab] = useState("overview");
  const [edit, setEdit] = useState<Edit>(null);
  const employee = useQuery({
    queryKey: ["employee", tenantId, id],
    queryFn: () => api<Employee>(`${employeeBase(tenantId)}/${id}`),
  });
  const personal = useQuery({
    queryKey: ["employee-personal", tenantId, id],
    queryFn: () =>
      api<PersonalView>(`${employeeBase(tenantId)}/${id}/personal`),
    enabled: tab === "personal" && permissions.has("employee.personal.view"),
  });
  const history = useQuery({
    queryKey: ["employee-history", tenantId, id],
    queryFn: () => api<History[]>(`${employeeBase(tenantId)}/${id}/history`),
    enabled: tab === "history" && permissions.has("employee.history.view"),
  });
  const draft = useQuery({
    queryKey: ["employee-draft", tenantId, id],
    queryFn: () =>
      api<Record<string, string>>(
        `${employeeBase(tenantId)}/${id}/draft-employment`,
      ),
    enabled: employee.data?.recordStatus === "DRAFT",
  });
  const tabs = [
    ["overview", "Overview"],
    ["custom", "Additional fields"],
    ...(permissions.has("employee.personal.view")
      ? [["personal", "Personal details"]]
      : []),
    ...(permissions.has("employee.employment.view")
      ? [["employment", "Employment"]]
      : []),
    ...(permissions.has("employee.history.view")
      ? [["history", "History"]]
      : []),
    ...(permissions.has("employee.account.manage")
      ? [["access", "Account access"]]
      : []),
  ];
  async function updated() {
    setEdit(null);
    await Promise.all([
      cache.invalidateQueries({ queryKey: ["employee", tenantId, id] }),
      cache.invalidateQueries({ queryKey: ["employees", tenantId] }),
      cache.invalidateQueries({ queryKey: ["employee-summary", tenantId] }),
      cache.invalidateQueries({
        queryKey: ["employee-personal", tenantId, id],
      }),
      cache.invalidateQueries({ queryKey: ["employee-history", tenantId, id] }),
    ]);
  }
  if (employee.isPending) return <Loading>Loading employee profile…</Loading>;
  if (employee.error)
    return (
      <ErrorState error={employee.error} retry={() => employee.refetch()} />
    );
  const e = employee.data;
  return (
    <>
      <Link
        className="back-link"
        to={`/people/employees${directorySearch ? "?" + directorySearch : ""}`}
      >
        Back to employee directory
      </Link>
      <EmployeeIdentityHeader employee={e} />
      <div className="button-row profile-actions">
        {permissions.has("employee.profile.update") && (
          <button className="secondary" onClick={() => setEdit("basic")}>
            Edit profile
          </button>
        )}
        {permissions.has("employee.employment.update") && (
          <button className="secondary" onClick={() => setEdit("employment")}>
            {e.recordStatus === "DRAFT"
              ? "Complete draft"
              : "Manage employment"}
          </button>
        )}
        {e.recordStatus !== "DRAFT" &&
          permissions.has("employee.profile.deactivate") &&
          permissions.has("employee.employment.update") && (
            <button className="text-button" onClick={() => setEdit("record")}>
              {e.recordStatus === "INACTIVE"
                ? "Reactivate record"
                : "Deactivate record"}
            </button>
          )}
      </div>
      {edit &&
      e.recordStatus === "DRAFT" &&
      edit === "employment" &&
      draft.isPending ? (
        <Loading>Recovering saved registration…</Loading>
      ) : edit &&
        e.recordStatus === "DRAFT" &&
        edit === "employment" &&
        draft.error ? (
        <ErrorState error={draft.error} />
      ) : edit ? (
        <ProfileEditor
          key={`${edit}-${e.version}`}
          mode={edit}
          employee={e}
          tenantId={tenantId}
          personal={personal.data}
          draftEmployment={draft.data}
          onCancel={() => setEdit(null)}
          onSaved={updated}
        />
      ) : (
        <section className="panel">
          <nav className="tabs" aria-label="Employee profile sections">
            {tabs.map(([key, label]) => (
              <button
                key={key}
                className={tab === key ? "selected" : ""}
                onClick={() => setTab(key)}
              >
                {label}
              </button>
            ))}
          </nav>
          {tab === "custom" && (
            <EmployeeCustomFields
              tenantId={tenantId}
              employeeId={e.id}
              canEdit={permissions.has("employee.profile.update")}
            />
          )}
          {tab === "access" && (
            <EmployeeAccounts
              tenantId={tenantId}
              employeeId={e.id}
              permissions={permissions}
              defaultEmail={e.workEmail ?? ""}
            />
          )}
          {tab === "overview" && (
            <dl className="profile-details">
              <Detail label="Legal entity" value={e.legalEntity} />
              <Detail label="Branch" value={e.branch} />
              <Detail label="Department" value={e.department} />
              <Detail label="Designation" value={e.designation} />
              <Detail label="Reporting manager" value={e.reportingManager} />
              <Detail label="Work location" value={e.workLocation} />
              <Detail label="Employment type" value={e.employmentType} />
              <Detail label="Record status" value={e.recordStatus} />
            </dl>
          )}
          {tab === "employment" && (
            <dl className="profile-details">
              <Detail label="Legal entity" value={e.legalEntity} />
              <Detail label="Employment type" value={e.employmentType} />
              <Detail label="Employee category" value={e.employeeCategory} />
              <Detail label="Lifecycle status" value={e.employmentStatus} />
              <Detail label="Probation" value={e.probationStatus} />
              <Detail
                label="Probation end date"
                value={formatDate(e.probationEndDate)}
              />
              <Detail
                label="Confirmed"
                value={formatDate(e.confirmationDate)}
              />
              <Detail
                label="Assignment effective from"
                value={formatDate(e.effectiveFrom)}
              />
            </dl>
          )}
          {tab === "personal" &&
            (personal.isPending ? (
              <Loading />
            ) : personal.error ? (
              <ErrorState error={personal.error} />
            ) : (
              <div className="form-panel">
                {permissions.has("employee.personal.update") && (
                  <button
                    className="secondary"
                    onClick={() => setEdit("personal")}
                  >
                    Edit private details
                  </button>
                )}
                <dl className="review-grid">
                  <Detail
                    label="Date of birth"
                    value={formatDate(
                      personal.data.personal?.dateOfBirth ?? null,
                    )}
                  />
                  <Detail
                    label="Personal email"
                    value={personal.data.personal?.personalEmail}
                  />
                  <Detail
                    label="Mobile"
                    value={personal.data.personal?.mobileNumber}
                  />
                  <Detail
                    label="Nationality"
                    value={personal.data.personal?.nationality}
                  />
                  <Detail
                    label="Qualification"
                    value={personal.data.personal?.qualification}
                  />
                  <Detail
                    label="Previous employer"
                    value={personal.data.personal?.previousEmployer}
                  />
                  {personal.data.addresses.map((a) => (
                    <Detail
                      key={a.type}
                      label={`${a.type.toLowerCase()} address`}
                      value={[
                        a.line1,
                        a.line2,
                        a.city,
                        a.state,
                        a.postalCode,
                        a.country,
                      ]
                        .filter(Boolean)
                        .join(", ")}
                    />
                  ))}
                  {personal.data.contacts.map((c, i) => (
                    <Detail
                      key={i}
                      label={`Emergency contact${c.primary ? " (primary)" : ""}`}
                      value={`${c.name} · ${c.relationship} · ${c.mobile}`}
                    />
                  ))}
                </dl>
              </div>
            ))}
          {tab === "history" &&
            (history.isPending ? (
              <Loading />
            ) : history.error ? (
              <ErrorState error={history.error} />
            ) : (
              <ol className="history-list">
                {history.data.map((event) => (
                  <li key={event.id}>
                    <div className="history-date">
                      {formatDate(event.effectiveDate)}
                    </div>
                    <div>
                      <h3>
                        {event.eventType.toLowerCase().replaceAll("_", " ")}
                      </h3>
                      <p>{event.reason}</p>
                      <HistoryChanges event={event} />
                      <small>
                        Recorded {new Date(event.changedAt).toLocaleString()} ·
                        Actor {event.changedBy}
                      </small>
                    </div>
                  </li>
                ))}
              </ol>
            ))}
        </section>
      )}
      <div className="development-note">
        Documents, custom fields and invitations will be integrated when their
        shared foundation services are available.
      </div>
    </>
  );
}
function HistoryChanges({ event }: { event: History }) {
  let before: Record<string, unknown> = {},
    after: Record<string, unknown> = {};
  try {
    before = event.previousValue ? JSON.parse(event.previousValue) : {};
    after = JSON.parse(event.newValue);
  } catch {
    return null;
  }
  const fields: Record<string, string> = {
    recordStatus: "Record status",
    employmentStatus: "Employment status",
    status: "Employment status",
    legalEntity: "Legal entity",
    branch: "Branch",
    department: "Department",
    designation: "Designation",
    reportingManager: "Reporting manager",
    workLocation: "Work location",
    employmentType: "Employment type",
    employeeCategory: "Employee category",
    probationStatus: "Probation status",
    probationEndDate: "Probation end date",
    confirmationDate: "Confirmation date",
  };
  if (after.status != null && before.status == null)
    before.status = before.employmentStatus;
  const entries = Object.entries(fields).filter(
    ([key]) => after[key] != null && before[key] !== after[key],
  );
  return entries.length ? (
    <dl className="history-changes">
      {entries.map(([key, label]) => (
        <div key={key}>
          <dt>{label}</dt>
          <dd>
            {before[key] == null
              ? "—"
              : String(before[key]).replaceAll("_", " ")}{" "}
            <span>→</span> {String(after[key]).replaceAll("_", " ")}
          </dd>
        </div>
      ))}
    </dl>
  ) : null;
}

function Detail({ label, value }: { label: string; value?: string | null }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value || "—"}</dd>
    </div>
  );
}

function ProfileEditor({
  mode,
  employee: e,
  tenantId,
  personal,
  draftEmployment,
  onCancel,
  onSaved,
}: {
  mode: Exclude<Edit, null>;
  employee: Employee;
  tenantId: string;
  personal?: PersonalView;
  draftEmployment?: Record<string, string>;
  onCancel: () => void;
  onSaved: () => Promise<void>;
}) {
  const masters = useMasters(tenantId);
  const [basic, setBasic] = useState<Basic>({
    firstName: e.firstName,
    middleName: e.middleName ?? "",
    lastName: e.lastName,
    displayName: e.displayName,
    workEmail: e.workEmail ?? "",
    workPhone: e.workPhone ?? "",
  });
  const [privateData, setPrivateData] = useState<PersonalView>(
    personal ?? {
      personal: { ...emptyPersonal },
      addresses: [],
      contacts: [],
      version: e.version,
    },
  );
  const [employment, setEmployment] = useState<Employment>({
    ...emptyEmployment,
    legalEntityId: e.legalEntityId ?? "",
    branchId: e.branchId ?? "",
    departmentId: e.departmentId ?? "",
    designationId: e.designationId ?? "",
    workLocationId: e.workLocationId ?? "",
    jobGradeId: e.jobGradeId,
    employmentTypeId: e.employmentTypeId ?? "",
    employeeCategoryId: e.employeeCategoryId,
    reportingManagerId: e.reportingManagerId,
    joiningDate: e.joiningDate ?? "",
    status: e.employmentStatus ?? "ACTIVE",
    probationStatus: e.probationStatus ?? "NOT_APPLICABLE",
    probationEndDate: e.probationEndDate,
    confirmationDate: e.confirmationDate,
    ...(e.recordStatus === "DRAFT"
      ? Object.fromEntries(
          Object.entries(draftEmployment ?? {}).map(([key, value]) => [
            key,
            value === "" &&
            [
              "jobGradeId",
              "employeeCategoryId",
              "reportingManagerId",
              "probationEndDate",
              "confirmationDate",
            ].includes(key)
              ? null
              : value,
          ]),
        )
      : {}),
  });
  const [effectiveDate, setEffectiveDate] = useState(
    new Date().toISOString().slice(0, 10),
  );
  const [reason, setReason] = useState("");
  const [managerSearch, setManagerSearch] = useState("");
  const managers = useQuery({
    queryKey: ["manager-options", tenantId, managerSearch],
    queryFn: () =>
      api<Page<Employee>>(
        `${employeeBase(tenantId)}?size=100&status=ACTIVE&recordStatus=ACTIVE&search=${encodeURIComponent(managerSearch)}`,
      ),
    enabled: mode === "employment",
  });
  const save = useMutation({
    mutationFn: () => {
      let path = `${employeeBase(tenantId)}/${e.id}`,
        body: unknown,
        method = "PATCH";
      if (mode === "basic") body = { basic, version: e.version };
      else if (mode === "personal") {
        path += "/personal";
        body = { ...privateData, version: e.version };
      } else if (mode === "record") {
        path += "/record-status";
        body = {
          status: e.recordStatus === "INACTIVE" ? "ACTIVE" : "INACTIVE",
          reason,
          version: e.version,
        };
      } else if (e.recordStatus === "DRAFT") {
        path += "/publish";
        method = "POST";
        body = { employment, version: e.version };
      } else {
        path += "/employment";
        body = { employment, effectiveDate, reason, version: e.version };
      }
      return writeApi<Employee>(path, body, method);
    },
    onSuccess: onSaved,
  });
  return (
    <form
      className="panel form-panel"
      onSubmit={(event) => {
        event.preventDefault();
        save.mutate();
      }}
    >
      <h2>
        {mode === "basic"
          ? "Edit profile"
          : mode === "personal"
            ? "Edit private details"
            : mode === "record"
              ? "Change record status"
              : "Employment assignment"}
      </h2>
      {mode === "basic" && <BasicFields value={basic} onChange={setBasic} />}
      {mode === "personal" && (
        <>
          <PersonalFields
            value={privateData.personal ?? emptyPersonal}
            onChange={(personal) =>
              setPrivateData({ ...privateData, personal })
            }
          />
          <ContactFields
            addresses={privateData.addresses}
            contacts={privateData.contacts}
            onAddresses={(addresses) =>
              setPrivateData({ ...privateData, addresses })
            }
            onContacts={(contacts) =>
              setPrivateData({ ...privateData, contacts })
            }
          />
        </>
      )}
      {mode === "employment" &&
        (masters.isPending ? (
          <Loading />
        ) : masters.error ? (
          <ErrorState error={masters.error} />
        ) : (
          <>
            <EmploymentFields
              value={employment}
              onChange={setEmployment}
              masters={masters.data}
              managers={(managers.data?.items ?? []).filter(
                (m) => m.id !== e.id,
              )}
              managerSearch={managerSearch}
              onManagerSearch={setManagerSearch}
            />
            {e.recordStatus !== "DRAFT" && (
              <>
                <Field label="Effective date *">
                  <input
                    type="date"
                    required
                    value={effectiveDate}
                    onChange={(event) => setEffectiveDate(event.target.value)}
                  />
                </Field>
                <p className="form-hint">
                  Changes must take effect after {e.effectiveFrom} and cannot be
                  future dated. Earlier assignments remain in history.
                </p>
              </>
            )}
          </>
        ))}
      {(mode === "record" ||
        (mode === "employment" && e.recordStatus !== "DRAFT")) && (
        <Field label="Reason *">
          <textarea
            required
            maxLength={1000}
            value={reason}
            onChange={(event) => setReason(event.target.value)}
          />
        </Field>
      )}
      {mode === "record" && (
        <p>
          Employee record status and application login access are independent.
          This action does not change login access.
        </p>
      )}
      {save.error && <ErrorState error={save.error} />}
      <div className="form-actions">
        <button type="button" className="secondary" onClick={onCancel}>
          Cancel
        </button>
        <button
          className="primary"
          disabled={save.isPending || (mode === "employment" && !masters.data)}
        >
          {save.isPending ? "Saving…" : "Save changes"}
        </button>
      </div>
    </form>
  );
}
