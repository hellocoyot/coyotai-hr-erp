import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi, type Profile, type Tenant } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { fileToBase64 } from "./shared";
import "./admin.css";

const fields: [keyof Profile, string, number, boolean?][] = [
  ["name", "Organization name *", 200, true],
  ["industry", "Industry", 100],
  ["country", "Country code *", 2, true],
  ["state", "State", 100],
  ["email", "Email", 254],
  ["phone", "Phone", 30],
  ["website", "Website (https://…)", 200],
  ["defaultLanguage", "Default language code *", 5, true],
  ["currency", "Currency code *", 3, true],
  ["timeZone", "Time zone *", 100, true],
];
const labels: Partial<Record<keyof Profile, string>> = {
  industry: "Industry",
  country: "Country",
  state: "State",
  address: "Address",
  email: "Email",
  phone: "Phone",
  website: "Website",
  defaultLanguage: "Default language",
  currency: "Currency",
  timeZone: "Time zone",
};

export function CompanyProfile({
  tenant,
  permissions,
}: {
  tenant: Tenant;
  permissions: Set<string>;
}) {
  const active = ["ACTIVE", "TRIAL"].includes(tenant.status);
  const base = `/api/v1/tenant/${tenant.id}/organization/profile`;
  const cache = useQueryClient();
  const [form, setForm] = useState<Profile | null>(null);
  const profile = useQuery({
    queryKey: ["profile", tenant.id],
    queryFn: () => api<Profile>(base),
    enabled: active,
  });
  const done = (saved: Profile) => {
    cache.setQueryData(["profile", tenant.id], saved);
    // Keep the open form usable after a logo change: it needs the new version.
    setForm((f) =>
      f
        ? {
            ...f,
            version: saved.version,
            logoType: saved.logoType,
            logoBase64: saved.logoBase64,
          }
        : f,
    );
  };
  const save = useMutation({
    mutationFn: () => writeApi<Profile>(base, form, "PUT"),
    onSuccess: (saved) => {
      done(saved);
      setForm(null);
    },
  });
  const logo = useMutation({
    mutationFn: async (file: File | null) => {
      const version = profile.data!.version;
      return file
        ? writeApi<Profile>(
            `${base}/logo`,
            { base64: await fileToBase64(file), version },
            "PUT",
          )
        : writeApi<Profile>(`${base}/logo?version=${version}`, {}, "DELETE");
    },
    onSuccess: done,
  });
  const canEdit = permissions.has("organization.manage");
  const set = (key: keyof Profile, value: string) =>
    setForm((f) => (f ? { ...f, [key]: value } : f));

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ORGANIZATION</div>
          <h1>Company profile</h1>
          <p className="intro">The details of your selected organization.</p>
        </div>
        {canEdit && profile.data && !form && (
          <button
            className="primary"
            onClick={() => {
              save.reset();
              logo.reset();
              setForm(profile.data);
            }}
          >
            Edit profile
          </button>
        )}
      </div>
      <section className="panel">
        {!active ? (
          <EmptyState title="Workspace unavailable">
            This organization is {tenant.status.toLowerCase()}. Contact your
            administrator.
          </EmptyState>
        ) : profile.isPending ? (
          <Loading />
        ) : profile.error ? (
          <ErrorState error={profile.error} retry={() => profile.refetch()} />
        ) : form ? (
          <form
            className="form-panel"
            onSubmit={(e) => {
              e.preventDefault();
              save.mutate();
            }}
          >
            <div className="form-grid">
              {fields.map(([key, label, max, required]) => (
                <Field key={key} label={label}>
                  <input
                    required={required}
                    maxLength={max}
                    type={key === "email" ? "email" : "text"}
                    value={String(form[key] ?? "")}
                    onChange={(e) => set(key, e.target.value)}
                  />
                </Field>
              ))}
              <Field label="Address">
                <textarea
                  maxLength={500}
                  value={form.address ?? ""}
                  onChange={(e) => set("address", e.target.value)}
                />
              </Field>
              <Field label="Logo (PNG or JPEG, up to 200 KB)">
                <input
                  type="file"
                  accept="image/png,image/jpeg"
                  disabled={logo.isPending}
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (file) logo.mutate(file);
                    e.target.value = "";
                  }}
                />
              </Field>
            </div>
            <p className="admin-hint">
              The company code and the name in the company list are set by the
              platform administrator.
            </p>
            {form.logoBase64 && (
              <div className="admin-actions">
                <img
                  className="company-logo"
                  alt="Company logo"
                  src={`data:${form.logoType};base64,${form.logoBase64}`}
                />
                <button
                  type="button"
                  className="text-button"
                  onClick={() => logo.mutate(null)}
                >
                  Remove logo
                </button>
              </div>
            )}
            {logo.error && (
              <ErrorState
                error={logo.error}
                title="We couldn’t change the logo"
              />
            )}
            {save.error && (
              <ErrorState
                error={save.error}
                title="We couldn’t save the profile"
              />
            )}
            <div className="admin-actions">
              <button className="primary" disabled={save.isPending}>
                Save profile
              </button>
              <button
                type="button"
                className="secondary"
                onClick={() => setForm(null)}
              >
                Cancel
              </button>
            </div>
          </form>
        ) : (
          <>
            <div className="profile-heading">
              {profile.data.logoBase64 && (
                <img
                  className="company-logo"
                  alt="Company logo"
                  src={`data:${profile.data.logoType};base64,${profile.data.logoBase64}`}
                />
              )}
              <div>
                <h2>{profile.data.name}</h2>
                <p>{tenant.code}</p>
              </div>
              <Status value={tenant.status} />
            </div>
            <dl className="profile-details">
              {Object.entries(labels).map(([key, label]) => (
                <div key={key}>
                  <dt>{label}</dt>
                  <dd>{String(profile.data[key as keyof Profile] ?? "—")}</dd>
                </div>
              ))}
            </dl>
          </>
        )}
      </section>
    </>
  );
}
