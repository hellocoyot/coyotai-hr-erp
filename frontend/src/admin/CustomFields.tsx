import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";
import "./admin.css";

export type CustomField = {
  id: string;
  key: string;
  label: string;
  type: string;
  required: boolean;
  status: string;
  defaultValue: string | null;
  options: string[];
  displayOrder: number;
  version: number;
};
const types: Record<string, string> = {
  TEXT: "Short text",
  TEXTAREA: "Long text",
  NUMBER: "Number",
  DATE: "Date",
  DROPDOWN: "Dropdown",
  CHECKBOX: "Checkbox",
};
const empty = {
  id: "",
  key: "",
  label: "",
  type: "TEXT",
  required: false,
  status: "ACTIVE",
  defaultValue: "",
  optionText: "",
  displayOrder: 0,
  version: 0,
};

export function CustomFields({ tenantId }: PeopleProps) {
  const path = `/api/v1/tenant/${tenantId}/configuration/custom-fields`;
  const cache = useQueryClient();
  const fields = useQuery({
    queryKey: ["custom-fields", tenantId],
    queryFn: () => api<CustomField[]>(path),
  });
  const [form, setForm] = useState<typeof empty | null>(null);
  const save = useMutation({
    mutationFn: () => {
      const { id, optionText, ...rest } = form!;
      return writeApi<CustomField>(
        id ? `${path}/${id}` : path,
        {
          ...rest,
          options:
            rest.type === "DROPDOWN"
              ? optionText
                  .split("\n")
                  .map((o) => o.trim())
                  .filter(Boolean)
              : [],
        },
        id ? "PUT" : "POST",
      );
    },
    onSuccess: async () => {
      setForm(null);
      await cache.invalidateQueries({ queryKey: ["custom-fields", tenantId] });
      await cache.invalidateQueries({
        queryKey: ["employee-custom-fields", tenantId],
      });
    },
  });
  const set = (patch: Partial<typeof empty>) =>
    setForm((f) => (f ? { ...f, ...patch } : f));
  const open = (f?: CustomField) => {
    save.reset();
    setForm(
      f
        ? {
            ...f,
            defaultValue: f.defaultValue ?? "",
            optionText: f.options.join("\n"),
          }
        : empty,
    );
  };
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ADMINISTRATION</div>
          <h1>Custom fields</h1>
          <p className="intro">
            Extra fields for your employee records. They appear on each
            employee’s page under “Additional fields”.
          </p>
        </div>
        <button className="primary" onClick={() => open()}>
          Add field
        </button>
      </div>
      {form && (
        <form
          className="panel form-panel admin-form"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate();
          }}
        >
          <h2>{form.id ? "Edit field" : "Add field"}</h2>
          <div className="form-grid">
            <Field label="Label *">
              <input
                required
                maxLength={100}
                value={form.label}
                onChange={(e) => set({ label: e.target.value })}
              />
            </Field>
            <Field label="Key *">
              <input
                required
                disabled={!!form.id}
                pattern="[a-z][a-z0-9_]{1,39}"
                title="Lowercase letters, numbers and _, starting with a letter"
                value={form.key}
                onChange={(e) => set({ key: e.target.value.toLowerCase() })}
              />
            </Field>
            <Field label="Type">
              <select
                disabled={!!form.id}
                value={form.type}
                onChange={(e) =>
                  set({ type: e.target.value, defaultValue: "" })
                }
              >
                {Object.entries(types).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </Field>
            {form.type === "DROPDOWN" && (
              <Field label="Options, one per line *">
                <textarea
                  required
                  value={form.optionText}
                  onChange={(e) => set({ optionText: e.target.value })}
                />
              </Field>
            )}
            <Field label="Default value">
              <input
                maxLength={2000}
                placeholder={
                  form.type === "DATE"
                    ? "YYYY-MM-DD"
                    : form.type === "CHECKBOX"
                      ? "true or false"
                      : ""
                }
                value={form.defaultValue}
                onChange={(e) => set({ defaultValue: e.target.value })}
              />
            </Field>
            <Field label="Order">
              <input
                type="number"
                min={0}
                max={10000}
                required
                value={form.displayOrder}
                onChange={(e) => set({ displayOrder: Number(e.target.value) })}
              />
            </Field>
            <Field label="Status">
              <select
                value={form.status}
                onChange={(e) => set({ status: e.target.value })}
              >
                <option>ACTIVE</option>
                <option>INACTIVE</option>
              </select>
            </Field>
          </div>
          <label className="admin-check">
            <input
              type="checkbox"
              checked={form.required}
              onChange={(e) => set({ required: e.target.checked })}
            />
            Required when the additional fields are saved
          </label>
          {save.error && (
            <ErrorState
              error={save.error}
              title="We couldn’t save this field"
            />
          )}
          <div className="admin-actions">
            <button className="primary" disabled={save.isPending}>
              Save field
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
      )}
      <section className="panel">
        {fields.isPending ? (
          <Loading />
        ) : fields.error ? (
          <ErrorState error={fields.error} retry={() => fields.refetch()} />
        ) : !fields.data.length ? (
          <EmptyState title="No custom fields yet">
            Add a field to record something the standard employee page does not
            have.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Label</th>
                  <th>Key</th>
                  <th>Type</th>
                  <th>Required</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {fields.data.map((f) => (
                  <tr key={f.id}>
                    <td data-label="Label">{f.label}</td>
                    <td data-label="Key">{f.key}</td>
                    <td data-label="Type">{types[f.type]}</td>
                    <td data-label="Required">{f.required ? "Yes" : "No"}</td>
                    <td data-label="Status">
                      <Status value={f.status} />
                    </td>
                    <td data-label="Action">
                      <button className="text-button" onClick={() => open(f)}>
                        Edit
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
