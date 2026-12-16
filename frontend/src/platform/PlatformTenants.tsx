import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { CredentialNotice, type LoginResult } from "../operations/GiveLoginAccess";

export type PlatformTenant = {
  id: string;
  code: string;
  name: string;
  status: string;
  deploymentType: string;
  version: number;
  createdAt: string;
  updatedAt: string;
  country: string;
  currency: string;
  timeZone: string;
};
type Event = { action: string; detail: string | null; actorName: string; occurredAt: string };
type Detail = { tenant: PlatformTenant; history: Event[] };
type Created = {
  tenant: PlatformTenant;
  adminLoginName: string;
  adminDisplayName: string;
  temporaryPassword: string | null;
  adminLoginExisted: boolean;
};

const when = (value: string) => new Date(value).toLocaleString();
const ACTIONS: Record<string, string> = {
  "platform.tenant.created": "Company created",
  "platform.tenant.status_changed": "Status changed",
  "platform.tenant.renamed": "Renamed",
  "platform.tenant.code_changed": "Code changed",
};
const timeZones = (): string[] => {
  try {
    return (Intl as unknown as { supportedValuesOf(k: string): string[] }).supportedValuesOf("timeZone");
  } catch {
    return ["Asia/Kolkata", "UTC"];
  }
};

/**
 * Platform administration: the companies running on this system. A platform administrator is not a member of
 * any company and sees none of their records here — only the company list, its status and a change history.
 */
export function PlatformTenants() {
  const cache = useQueryClient();
  const list = useQuery({
    queryKey: ["platform-tenants"],
    queryFn: () => api<PlatformTenant[]>("/api/v1/platform/tenants"),
  });
  const [creating, setCreating] = useState(false);
  const [openId, setOpenId] = useState<string | undefined>();
  const [issued, setIssued] = useState<Created | undefined>();

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">PLATFORM</div>
          <h1>Companies</h1>
          <p className="intro">
            The companies that use this system. Creating a company also creates
            its first administrator, who then sets up the rest of the company.
            You do not see any company's employee records here.
          </p>
        </div>
        {!creating && !issued && (
          <button className="primary" onClick={() => { setCreating(true); setOpenId(undefined); }}>
            Add company
          </button>
        )}
      </div>
      {issued && (
        <section className="panel">
          <h2>Company “{issued.tenant.name}” created</h2>
          {issued.temporaryPassword ? (
            <CredentialNotice
              result={{
                membershipId: issued.tenant.id,
                displayName: issued.adminDisplayName,
                loginName: issued.adminLoginName,
                temporaryPassword: issued.temporaryPassword,
                accessScope: "TENANT",
              } satisfies LoginResult}
              onDone={() => setIssued(undefined)}
            />
          ) : (
            <div className="credential-box" role="status">
              <h3>{issued.adminDisplayName} is the first administrator</h3>
              <p>
                This person already had a login (<code>{issued.adminLoginName}</code>), so
                nothing new was created and there is no password to pass on. They keep
                their own password and will see this company in their company list the
                next time they open the app.
              </p>
              <button className="primary" onClick={() => setIssued(undefined)}>
                OK
              </button>
            </div>
          )}
        </section>
      )}
      {creating && (
        <CreateCompany
          onCancel={() => setCreating(false)}
          onCreated={async (created) => {
            setCreating(false);
            setIssued(created);
            await cache.invalidateQueries({ queryKey: ["platform-tenants"] });
          }}
        />
      )}
      {openId && (
        <CompanyDetail
          id={openId}
          onClose={() => setOpenId(undefined)}
          onChanged={() => cache.invalidateQueries({ queryKey: ["platform-tenants"] })}
        />
      )}
      <section className="panel">
        {list.isPending ? (
          <Loading />
        ) : list.error ? (
          <ErrorState error={list.error} retry={() => list.refetch()} />
        ) : !list.data.length ? (
          <EmptyState title="No companies yet">Add the first company to get started.</EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="stack-table">
              <thead>
                <tr>
                  <th>Company</th>
                  <th>Code</th>
                  <th>Status</th>
                  <th>Country</th>
                  <th>Created</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {list.data.map((t) => (
                  <tr key={t.id}>
                    <td data-label="Company">{t.name}</td>
                    <td data-label="Code">{t.code}</td>
                    <td data-label="Status">
                      <Status value={t.status} />
                    </td>
                    <td data-label="Country">{t.country ?? "—"}</td>
                    <td data-label="Created">{when(t.createdAt)}</td>
                    <td data-label="Action">
                      <button
                        className="text-button"
                        onClick={() => { setOpenId(t.id); setCreating(false); }}
                      >
                        Open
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

function CreateCompany({
  onCancel,
  onCreated,
}: {
  onCancel: () => void;
  onCreated: (created: Created) => void | Promise<void>;
}) {
  const [form, setForm] = useState({
    code: "",
    name: "",
    status: "TRIAL",
    country: "IN",
    currency: "INR",
    timeZone: "Asia/Kolkata",
    adminLogin: "NEW",
    adminFirstName: "",
    adminLastName: "",
    adminEmail: "",
  });
  const existing = form.adminLogin === "EXISTING";
  const set = (key: keyof typeof form, value: string) => setForm({ ...form, [key]: value });
  const create = useMutation({
    mutationFn: () =>
      writeApi<Created>("/api/v1/platform/tenants", {
        ...form,
        code: form.code.trim(),
        name: form.name.trim(),
        adminEmail: form.adminEmail.trim(),
        adminFirstName: existing ? null : form.adminFirstName.trim(),
        adminLastName: existing ? null : form.adminLastName.trim(),
      }),
    onSuccess: (created) => onCreated(created),
  });
  return (
    <form
      className="panel form-panel"
      onSubmit={(e) => {
        e.preventDefault();
        create.mutate();
      }}
    >
      <h2>Add company</h2>
      <h3>Company</h3>
      <div className="form-grid">
        <Field label="Code *">
          <input
            required
            pattern="[A-Z][A-Z0-9_]{1,39}"
            maxLength={40}
            title="2 to 40 capital letters, digits or underscores, starting with a letter."
            value={form.code}
            onChange={(e) => set("code", e.target.value.toUpperCase())}
          />
        </Field>
        <Field label="Name *">
          <input required minLength={2} maxLength={200} value={form.name} onChange={(e) => set("name", e.target.value)} />
        </Field>
        <Field label="Status">
          <select value={form.status} onChange={(e) => set("status", e.target.value)}>
            <option value="TRIAL">Trial</option>
            <option value="ACTIVE">Active</option>
          </select>
        </Field>
        <Field label="Country (2 letters) *">
          <input required pattern="[A-Z]{2}" maxLength={2} value={form.country} onChange={(e) => set("country", e.target.value.toUpperCase())} />
        </Field>
        <Field label="Currency (3 letters) *">
          <input required pattern="[A-Z]{3}" maxLength={3} value={form.currency} onChange={(e) => set("currency", e.target.value.toUpperCase())} />
        </Field>
        <Field label="Time zone *">
          <input required list="platform-time-zones" maxLength={100} value={form.timeZone} onChange={(e) => set("timeZone", e.target.value)} />
          <datalist id="platform-time-zones">
            {timeZones().map((z) => (
              <option key={z} value={z} />
            ))}
          </datalist>
        </Field>
      </div>
      <h3>First administrator</h3>
      <div className="form-grid">
        <Field label="Login">
          <select value={form.adminLogin} onChange={(e) => set("adminLogin", e.target.value)}>
            <option value="NEW">New login (create it now)</option>
            <option value="EXISTING">Existing login (the person already signs in)</option>
          </select>
        </Field>
      </div>
      <p className="form-hint">
        {existing
          ? "Use this when the person already has a login, for example because they administer another company. Nothing new is created and their password does not change; they will see both companies in their company list."
          : "This person gets a new login and every permission in the company. You will see a one-time temporary password to pass on; they must choose their own password at first sign-in."}
      </p>
      <div className="form-grid">
        {!existing && (
          <>
            <Field label="First name *">
              <input required maxLength={100} value={form.adminFirstName} onChange={(e) => set("adminFirstName", e.target.value)} />
            </Field>
            <Field label="Last name *">
              <input required maxLength={100} value={form.adminLastName} onChange={(e) => set("adminLastName", e.target.value)} />
            </Field>
          </>
        )}
        <Field label={existing ? "Existing login email *" : "Login email *"}>
          <input required type="email" maxLength={254} value={form.adminEmail} onChange={(e) => set("adminEmail", e.target.value)} />
        </Field>
      </div>
      {create.error && <ErrorState error={create.error} title="We couldn’t create the company" />}
      <div className="form-actions">
        <button type="button" className="secondary" disabled={create.isPending} onClick={onCancel}>
          Cancel
        </button>
        <button className="primary" disabled={create.isPending}>
          {create.isPending ? "Creating…" : "Create company"}
        </button>
      </div>
    </form>
  );
}

function CompanyDetail({
  id,
  onClose,
  onChanged,
}: {
  id: string;
  onClose: () => void;
  onChanged: () => void | Promise<unknown>;
}) {
  const cache = useQueryClient();
  const detail = useQuery({
    queryKey: ["platform-tenant", id],
    queryFn: () => api<Detail>(`/api/v1/platform/tenants/${id}`),
  });
  return (
    <section className="panel form-panel">
      {detail.isPending ? (
        <Loading />
      ) : detail.error ? (
        <ErrorState error={detail.error} retry={() => detail.refetch()} />
      ) : (
        <CompanyEditor
          key={`${detail.data.tenant.id}-${detail.data.tenant.version}`}
          data={detail.data}
          onClose={onClose}
          onSaved={async (next) => {
            cache.setQueryData(["platform-tenant", id], next);
            await onChanged();
          }}
        />
      )}
    </section>
  );
}

function CompanyEditor({
  data,
  onClose,
  onSaved,
}: {
  data: Detail;
  onClose: () => void;
  onSaved: (next: Detail) => void | Promise<unknown>;
}) {
  const t = data.tenant;
  const [code, setCode] = useState(t.code);
  const [name, setName] = useState(t.name);
  const [status, setStatus] = useState(t.status);
  const [reason, setReason] = useState("");
  const suspending = status === "SUSPENDED" && t.status !== "SUSPENDED";
  const save = useMutation({
    mutationFn: () =>
      writeApi<Detail>(
        `/api/v1/platform/tenants/${t.id}`,
        { code: code.trim(), name: name.trim(), status, reason: reason.trim() || null, version: t.version },
        "PUT",
      ),
    onSuccess: (next) => onSaved(next),
  });
  const unchanged = code.trim() === t.code && name.trim() === t.name && status === t.status;
  return (
    <>
      <h2>{t.name}</h2>
      <p className="form-hint">
        {t.country}, {t.currency}, {t.timeZone}
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.mutate();
        }}
      >
        <div className="form-grid">
          <Field label="Code *">
            <input
              required
              pattern="[A-Z][A-Z0-9_]{1,39}"
              maxLength={40}
              title="2 to 40 capital letters, digits or underscores, starting with a letter."
              value={code}
              onChange={(e) => setCode(e.target.value.toUpperCase())}
            />
          </Field>
          <Field label="Name *">
            <input required minLength={2} maxLength={200} value={name} onChange={(e) => setName(e.target.value)} />
          </Field>
          <Field label="Status">
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="TRIAL">Trial</option>
              <option value="ACTIVE">Active</option>
              <option value="SUSPENDED">Suspended</option>
            </select>
          </Field>
          {suspending && (
            <Field label="Reason for suspending *">
              <input required maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
            </Field>
          )}
        </div>
        {code.trim() !== t.code && (
          <p className="role-note">
            The code is the short label people see in the company list. Changing it does not affect any data, but
            people who know the company by its old code will see the new one.
          </p>
        )}
        {suspending && (
          <p className="role-note">
            Suspending stops everyone in this company from signing in to it at
            once. Nothing is deleted; set it back to Active to restore access.
          </p>
        )}
        {save.error && <ErrorState error={save.error} title="We couldn’t save this company" />}
        <div className="form-actions">
          <button type="button" className="secondary" onClick={onClose}>
            Close
          </button>
          <button className="primary" disabled={save.isPending || unchanged}>
            {save.isPending ? "Saving…" : "Save changes"}
          </button>
        </div>
      </form>
      <h3>History</h3>
      {!data.history.length ? (
        <p className="form-hint">No changes recorded yet.</p>
      ) : (
        <div className="table-wrap">
          <table className="stack-table history-table">
            <thead>
              <tr>
                <th>When</th>
                <th>What</th>
                <th>Details</th>
                <th>By</th>
              </tr>
            </thead>
            <tbody>
              {data.history.map((h, i) => (
                <tr key={i}>
                  <td data-label="When">{when(h.occurredAt)}</td>
                  <td data-label="What">{ACTIONS[h.action] ?? h.action}</td>
                  <td data-label="Details">{h.detail ?? "—"}</td>
                  <td data-label="By">{h.actorName}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}
