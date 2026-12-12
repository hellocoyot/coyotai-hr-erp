import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api, writeApi } from "../api";
import { Loading, ErrorState, EmptyState } from "../components";
import { base } from "../people/api";
import {
  EmployeeIdentityHeader,
  EmployeeEmploymentFacts,
} from "../people/EmployeePresentation";
import { ContactFields, Field } from "../people/EmployeeForms";
import type { PeopleProps, Page, PersonalView } from "../people/types";
import type { Dashboard, EssProfile, Notice } from "./types";

export function SelfServiceDashboard({ tenantId }: PeopleProps) {
  const dashboard = useQuery({
    queryKey: ["ess-dashboard", tenantId],
    queryFn: () => api<Dashboard>(`${base(tenantId)}/me/dashboard`),
  });
  if (dashboard.isPending)
    return <Loading>Loading your employee workspace…</Loading>;
  if (dashboard.error)
    return (
      <ErrorState error={dashboard.error} retry={() => dashboard.refetch()} />
    );
  const d = dashboard.data;
  return (
    <>
      <div className="eyebrow">EMPLOYEE SELF-SERVICE</div>
      <EmployeeIdentityHeader employee={d.employee} />
      <p className="intro">
        Your profile, joining checklist and updates, together in one workspace.
      </p>
      <div className="metric-grid">
        {[
          [
            "Onboarding in progress",
            d.pendingOnboarding,
            "/self-service/onboarding",
          ],
          [
            "Incomplete checklist tasks",
            d.incompleteTasks,
            "/self-service/onboarding",
          ],
          [
            "Unread notifications",
            d.unreadNotifications,
            "/self-service/notifications",
          ],
        ].map(([label, value, path]) => (
          <Link className="metric" key={String(label)} to={String(path)}>
            <span>{label}</span>
            <strong>{value}</strong>
            <small>View details</small>
          </Link>
        ))}
      </div>
      <section className="panel">
        <div className="panel-heading">
          <h2>Your employment</h2>
          <Link className="text-button" to="/self-service/profile">
            View my profile
          </Link>
        </div>
        <EmployeeEmploymentFacts employee={d.employee} />
      </section>
    </>
  );
}

export function SelfServiceProfile({ tenantId, permissions }: PeopleProps) {
  const profile = useQuery({
    queryKey: ["ess-profile", tenantId],
    queryFn: () => api<EssProfile>(`${base(tenantId)}/me/employee-profile`),
  });
  const [editing, setEditing] = useState(false);
  if (profile.isPending) return <Loading>Loading your profile…</Loading>;
  if (profile.error)
    return <ErrorState error={profile.error} retry={() => profile.refetch()} />;
  const p = profile.data;
  return (
    <>
      <div className="eyebrow">MY PROFILE</div>
      <EmployeeIdentityHeader employee={p.employee} />
      {editing ? (
        <ContactEditor
          key={p.employee.version}
          tenantId={tenantId}
          profile={p}
          cancel={() => setEditing(false)}
          saved={() => {
            setEditing(false);
            profile.refetch();
          }}
        />
      ) : (
        <>
          <section className="panel">
            <div className="panel-heading">
              <h2>Personal & contact information</h2>
              {permissions.has("ess.profile.update") &&
                Object.values(p.policies).includes("DIRECT_EDIT") && (
                  <button
                    className="secondary"
                    onClick={() => setEditing(true)}
                  >
                    Edit permitted details
                  </button>
                )}
            </div>
            <dl className="profile-details">
              {Object.entries({
                "Personal email": p.personal.personal?.personalEmail,
                Mobile: p.personal.personal?.mobileNumber,
                "Alternate mobile": p.personal.personal?.alternateMobile,
                Nationality: p.personal.personal?.nationality,
                Qualification: p.personal.personal?.qualification,
              }).map(([key, value]) => (
                <div key={key}>
                  <dt>{key}</dt>
                  <dd>{value || "—"}</dd>
                </div>
              ))}
              {p.personal.addresses.map((a) => (
                <div key={a.type}>
                  <dt>{a.type.toLowerCase()} address</dt>
                  <dd>
                    {[
                      a.line1,
                      a.line2,
                      a.city,
                      a.state,
                      a.postalCode,
                      a.country,
                    ]
                      .filter(Boolean)
                      .join(", ")}
                  </dd>
                </div>
              ))}
              {p.personal.contacts.map((c, i) => (
                <div key={i}>
                  <dt>Emergency contact{c.primary ? " (primary)" : ""}</dt>
                  <dd>
                    {c.name} · {c.relationship} · {c.mobile}
                  </dd>
                </div>
              ))}
            </dl>
          </section>
          <section className="panel section-gap">
            <div className="panel-heading">
              <h2>Employment information</h2>
              <span className="count">Managed by HR</span>
            </div>
            <EmployeeEmploymentFacts employee={p.employee} />
          </section>
          <p className="development-note">
            Your organization controls which contact details can be edited.
            Fields requiring approval remain unchanged until an approval service
            is available.
          </p>
        </>
      )}
    </>
  );
}
function ContactEditor({
  tenantId,
  profile,
  cancel,
  saved,
}: {
  tenantId: string;
  profile: EssProfile;
  cancel: () => void;
  saved: () => void;
}) {
  const cache = useQueryClient();
  const [draft, setDraft] = useState<PersonalView>(profile.personal);
  const [email, setEmail] = useState(
    profile.personal.personal?.personalEmail ?? "",
  );
  const [mobile, setMobile] = useState(
    profile.personal.personal?.mobileNumber ?? "",
  );
  const [alternate, setAlternate] = useState(
    profile.personal.personal?.alternateMobile ?? "",
  );
  const [fields, setFields] = useState<string[]>([]);
  function mark(key: string) {
    setFields((current) =>
      current.includes(key) ? current : [...current, key],
    );
  }
  const save = useMutation({
    mutationFn: () =>
      writeApi<EssProfile>(
        `${base(tenantId)}/me/employee-profile/contact`,
        {
          fields,
          personalEmail: email || null,
          mobileNumber: mobile || null,
          alternateMobile: alternate || null,
          addresses: draft.addresses.filter((a) => a.line1.trim()),
          emergencyContacts: draft.contacts.filter(
            (c) => c.name.trim() || c.mobile.trim(),
          ),
          version: profile.employee.version,
        },
        "PATCH",
      ),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: ["ess-profile", tenantId] });
      saved();
    },
  });
  return (
    <form
      className="panel form-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>Edit permitted contact details</h2>
      <div className="form-grid">
        {[
          ["personalEmail", "Personal email", email, setEmail],
          ["mobileNumber", "Mobile number", mobile, setMobile],
          ["alternateMobile", "Alternate mobile", alternate, setAlternate],
        ].map(([key, label, value, setValue]) =>
          profile.policies[String(key)] === "DIRECT_EDIT" ? (
            <Field key={String(key)} label={String(label)}>
              <input
                type={key === "personalEmail" ? "email" : "text"}
                maxLength={key === "personalEmail" ? 254 : 30}
                value={String(value)}
                onChange={(e) => {
                  (setValue as (v: string) => void)(e.target.value);
                  mark(String(key));
                }}
              />
            </Field>
          ) : null,
        )}
      </div>
      {(profile.policies.addresses === "DIRECT_EDIT" ||
        profile.policies.emergencyContacts === "DIRECT_EDIT") && (
        <div className="ess-contact-sections">
          <ContactFields
            addressEditable={profile.policies.addresses === "DIRECT_EDIT"}
            emergencyEditable={
              profile.policies.emergencyContacts === "DIRECT_EDIT"
            }
            addresses={draft.addresses}
            contacts={draft.contacts}
            onAddresses={(addresses) => {
              if (profile.policies.addresses === "DIRECT_EDIT") {
                setDraft({ ...draft, addresses });
                mark("addresses");
              }
            }}
            onContacts={(contacts) => {
              if (profile.policies.emergencyContacts === "DIRECT_EDIT") {
                setDraft({ ...draft, contacts });
                mark("emergencyContacts");
              }
            }}
          />
          <p className="form-hint">
            Address policy: {profile.policies.addresses.replaceAll("_", " ")}.
            Emergency contact policy:{" "}
            {profile.policies.emergencyContacts.replaceAll("_", " ")}.
          </p>
        </div>
      )}
      {save.error && <ErrorState error={save.error} />}
      <div className="form-actions">
        <button className="secondary" type="button" onClick={cancel}>
          Cancel
        </button>
        <button className="primary" disabled={save.isPending || !fields.length}>
          {save.isPending ? "Saving…" : "Save changes"}
        </button>
      </div>
    </form>
  );
}

export function Notifications({ tenantId }: PeopleProps) {
  const [page, setPage] = useState(0);
  const cache = useQueryClient();
  const query = useQuery({
    queryKey: ["notifications", tenantId, page],
    queryFn: () =>
      api<Page<Notice>>(`${base(tenantId)}/me/notifications?page=${page}`),
  });
  const read = useMutation({
    mutationFn: (id: string) =>
      writeApi<void>(`${base(tenantId)}/me/notifications/${id}/read`, {}),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: ["notifications", tenantId] });
      await cache.invalidateQueries({ queryKey: ["ess-dashboard", tenantId] });
    },
  });
  return (
    <>
      <div className="eyebrow">YOUR UPDATES</div>
      <h1>Notifications</h1>
      <p className="intro">
        Updates addressed to your account in this organization.
      </p>
      {read.error && <ErrorState error={read.error} />}
      <section className="panel">
        {query.isPending ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} />
        ) : !query.data.items.length ? (
          <EmptyState title="No notifications yet">
            Updates will appear here when an activity needs your attention.
          </EmptyState>
        ) : (
          <ul className="notice-list">
            {query.data.items.map((n) => (
              <li key={n.id} className={n.readAt ? "read" : "unread"}>
                <div>
                  <h3>{n.title}</h3>
                  <p>{n.message}</p>
                  <small>{new Date(n.createdAt).toLocaleString()}</small>
                </div>
                <div className="button-row">
                  <Link className="text-button" to={n.targetPath}>
                    View activity
                  </Link>
                  {!n.readAt && (
                    <button
                      className="secondary"
                      disabled={read.isPending}
                      onClick={() => read.mutate(n.id)}
                    >
                      Mark read
                    </button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
        {query.data && (
          <div className="pagination">
            <span>{query.data.total} notifications</span>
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
                disabled={(page + 1) * query.data.size >= query.data.total}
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
