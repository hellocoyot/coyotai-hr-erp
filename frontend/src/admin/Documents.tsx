import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";
import { fileToBase64, formatMoment } from "./shared";
import "./admin.css";

type Item = {
  id: string;
  title: string;
  category: string;
  visibility: string;
  status: string;
  version: number;
  filename: string;
  sizeBytes: number;
  createdAt: string;
};
type Listing = {
  items: Item[];
  dateFormat: string;
  maxFileKb: number;
  allowedTypes: string[];
};

// "shared" is the employee's read-only view of the documents published to employees.
export function Documents({
  tenantId,
  permissions,
  shared = false,
}: PeopleProps & { shared?: boolean }) {
  const root = `/api/v1/tenant/${tenantId}`;
  const path = shared ? `${root}/self-service/documents` : `${root}/documents`;
  const canManage = !shared && permissions.has("document.manage");
  const cache = useQueryClient();
  const documents = useQuery({
    queryKey: ["documents", tenantId, shared],
    queryFn: () => api<Listing>(path),
  });
  const [form, setForm] = useState<Partial<Item> | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const save = useMutation({
    mutationFn: async () => {
      const { id, title, category, visibility, status, version } = form!;
      return id
        ? writeApi<Item>(
            `${root}/documents/${id}`,
            { title, category, visibility, status, version },
            "PUT",
          )
        : writeApi<Item>(`${root}/documents`, {
            title,
            category,
            visibility,
            filename: file!.name,
            base64: await fileToBase64(file!),
          });
    },
    onSuccess: async () => {
      setForm(null);
      await cache.invalidateQueries({ queryKey: ["documents", tenantId] });
    },
  });
  const open = (item: Partial<Item>) => {
    save.reset();
    setFile(null);
    setForm(item);
  };
  const set = (patch: Partial<Item>) =>
    setForm((f) => (f ? { ...f, ...patch } : f));
  const data = documents.data;
  const tooBig = !!file && !!data && file.size > data.maxFileKb * 1024;
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">DOCUMENTS</div>
          <h1>Company documents</h1>
          <p className="intro">
            {shared
              ? "Documents your company has shared with employees."
              : "Policies, forms and other company files."}
          </p>
        </div>
        {canManage && (
          <button
            className="primary"
            onClick={() => open({ visibility: "ADMINS" })}
          >
            Upload document
          </button>
        )}
      </div>
      {form && data && (
        <form
          className="panel form-panel admin-form"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate();
          }}
        >
          <h2>{form.id ? "Edit document" : "Upload document"}</h2>
          <div className="form-grid">
            <Field label="Title *">
              <input
                required
                maxLength={150}
                value={form.title ?? ""}
                onChange={(e) => set({ title: e.target.value })}
              />
            </Field>
            <Field label="Category *">
              <input
                required
                maxLength={60}
                placeholder="For example: HR policy"
                value={form.category ?? ""}
                onChange={(e) => set({ category: e.target.value })}
              />
            </Field>
            <Field label="Who can see it">
              <select
                value={form.visibility}
                onChange={(e) => set({ visibility: e.target.value })}
              >
                <option value="ADMINS">Administrators only</option>
                <option value="EMPLOYEES">All employees</option>
              </select>
            </Field>
            {form.id ? (
              <Field label="Status">
                <select
                  value={form.status}
                  onChange={(e) => set({ status: e.target.value })}
                >
                  <option>ACTIVE</option>
                  <option>ARCHIVED</option>
                </select>
              </Field>
            ) : (
              <Field label="File *">
                <input
                  type="file"
                  required
                  accept={data.allowedTypes.map((t) => `.${t}`).join(",")}
                  onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                />
              </Field>
            )}
          </div>
          {!form.id && (
            <p className="admin-hint">
              Allowed: {data.allowedTypes.join(", ").toUpperCase()}, up to{" "}
              {data.maxFileKb} KB. File names may use English letters, numbers,
              spaces and _ ( ) . -
            </p>
          )}
          {tooBig && <p role="alert">This file is too large.</p>}
          {save.error && (
            <ErrorState
              error={save.error}
              title="We couldn’t save this document"
            />
          )}
          <div className="admin-actions">
            <button className="primary" disabled={save.isPending || tooBig}>
              Save document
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
        {documents.isPending ? (
          <Loading />
        ) : documents.error ? (
          <ErrorState
            error={documents.error}
            retry={() => documents.refetch()}
          />
        ) : !documents.data.items.length ? (
          <EmptyState title="No documents yet">
            {shared
              ? "Nothing has been shared with employees."
              : "Uploaded documents appear here."}
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Title</th>
                  <th>Category</th>
                  {!shared && <th>Seen by</th>}
                  {!shared && <th>Status</th>}
                  <th>Added</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {documents.data.items.map((d) => (
                  <tr key={d.id}>
                    <td data-label="Title">
                      <strong>{d.title}</strong>
                      <p className="admin-hint">
                        {d.filename}, {Math.ceil(d.sizeBytes / 1024)} KB
                      </p>
                    </td>
                    <td data-label="Category">{d.category}</td>
                    {!shared && (
                      <td data-label="Seen by">
                        {d.visibility === "ADMINS"
                          ? "Administrators"
                          : "All employees"}
                      </td>
                    )}
                    {!shared && (
                      <td data-label="Status">
                        <Status value={d.status} />
                      </td>
                    )}
                    <td data-label="Added">
                      {formatMoment(d.createdAt, documents.data.dateFormat)}
                    </td>
                    <td data-label="Action">
                      <a
                        className="text-button"
                        href={`${path}/${d.id}/file`}
                        download={d.filename}
                      >
                        Download
                      </a>{" "}
                      {canManage && (
                        <button className="text-button" onClick={() => open(d)}>
                          Edit
                        </button>
                      )}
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
