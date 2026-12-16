import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import type { CustomField } from "./CustomFields";
import "./admin.css";

type Data = { fields: CustomField[]; values: Record<string, string> };

export function EmployeeCustomFields({
  tenantId,
  employeeId,
  canEdit,
}: {
  tenantId: string;
  employeeId: string;
  canEdit: boolean;
}) {
  const path = `/api/v1/tenant/${tenantId}/employees/${employeeId}/custom-fields`;
  const cache = useQueryClient();
  const data = useQuery({
    queryKey: ["employee-custom-fields", tenantId, employeeId],
    queryFn: () => api<Data>(path),
  });
  const [form, setForm] = useState<Record<string, string> | null>(null);
  const save = useMutation({
    mutationFn: () => writeApi<Data>(path, { values: form }, "PUT"),
    onSuccess: (saved) => {
      cache.setQueryData(
        ["employee-custom-fields", tenantId, employeeId],
        saved,
      );
      setForm(null);
    },
  });
  if (data.isPending) return <Loading />;
  if (data.error)
    return <ErrorState error={data.error} retry={() => data.refetch()} />;
  const { fields, values } = data.data;
  if (!fields.length)
    return (
      <EmptyState title="No additional fields">
        An administrator can add them under Custom fields.
      </EmptyState>
    );
  if (!form)
    return (
      <div className="form-panel">
        {canEdit && (
          <button
            className="secondary"
            onClick={() => {
              save.reset();
              // A field with no saved value starts from its default.
              setForm(
                Object.fromEntries(
                  fields.map((f) => [
                    f.key,
                    values[f.key] ?? f.defaultValue ?? "",
                  ]),
                ),
              );
            }}
          >
            Edit additional fields
          </button>
        )}
        <dl className="profile-details">
          {fields.map((f) => (
            <div key={f.id}>
              <dt>{f.label}</dt>
              <dd>
                {f.type === "CHECKBOX" && values[f.key]
                  ? values[f.key] === "true"
                    ? "Yes"
                    : "No"
                  : (values[f.key] ?? "—")}
              </dd>
            </div>
          ))}
        </dl>
      </div>
    );
  const set = (key: string, value: string) =>
    setForm((f) => ({ ...f, [key]: value }));
  return (
    <form
      className="form-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <div className="form-grid">
        {fields.map((f) => {
          const label = f.label + (f.required ? " *" : "");
          const value = form[f.key] ?? "";
          if (f.type === "CHECKBOX")
            return (
              <label className="admin-check" key={f.id}>
                <input
                  type="checkbox"
                  required={f.required}
                  checked={value === "true"}
                  onChange={(e) => set(f.key, String(e.target.checked))}
                />
                {label}
              </label>
            );
          return (
            <Field key={f.id} label={label}>
              {f.type === "DROPDOWN" ? (
                <select
                  required={f.required}
                  value={value}
                  onChange={(e) => set(f.key, e.target.value)}
                >
                  <option value="">Choose…</option>
                  {f.options.map((o) => (
                    <option key={o}>{o}</option>
                  ))}
                </select>
              ) : f.type === "TEXTAREA" ? (
                <textarea
                  required={f.required}
                  maxLength={2000}
                  value={value}
                  onChange={(e) => set(f.key, e.target.value)}
                />
              ) : (
                <input
                  required={f.required}
                  maxLength={f.type === "TEXT" ? 200 : undefined}
                  type={
                    f.type === "DATE"
                      ? "date"
                      : f.type === "NUMBER"
                        ? "number"
                        : "text"
                  }
                  step={f.type === "NUMBER" ? "any" : undefined}
                  value={value}
                  onChange={(e) => set(f.key, e.target.value)}
                />
              )}
            </Field>
          );
        })}
      </div>
      {save.error && (
        <ErrorState error={save.error} title="We couldn’t save these fields" />
      )}
      <div className="admin-actions">
        <button className="primary" disabled={save.isPending}>
          Save additional fields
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
  );
}
