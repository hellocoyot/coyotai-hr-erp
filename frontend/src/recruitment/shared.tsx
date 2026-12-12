import type { ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "../api";
import { Field } from "../people/EmployeeForms";
import { base } from "../people/api";
import type { Definition } from "./types";
export const endpoint = (tenant: string) => `${base(tenant)}/recruitment`;
export const val = (f: FormData, name: string) => String(f.get(name) ?? "");
export function useDefinitions(tenant: string) {
  return useQuery({
    queryKey: ["recruitment-definitions", tenant],
    queryFn: () => api<Definition[]>(`${endpoint(tenant)}/definitions`),
  });
}
export function Text({
  name,
  label,
  initial = "",
  type = "text",
  required = true,
  readOnly = false,
}: {
  name: string;
  label: string;
  initial?: string | number | null;
  type?: string;
  required?: boolean;
  readOnly?: boolean;
}) {
  return (
    <Field label={label}>
      <input
        required={required}
        readOnly={readOnly}
        name={name}
        type={type}
        min={type === "number" ? 0 : undefined}
        step={type === "number" ? "any" : undefined}
        defaultValue={initial ?? ""}
        maxLength={type === "text" ? 2000 : undefined}
      />
    </Field>
  );
}
export function Select({
  name,
  label,
  initial = "",
  required = true,
  children,
}: {
  name: string;
  label: string;
  initial?: string | null;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <Field label={label}>
      <select required={required} name={name} defaultValue={initial ?? ""}>
        <option value="">Choose…</option>
        {children}
      </select>
    </Field>
  );
}
export function Pager({
  page,
  size,
  total,
  change,
}: {
  page: number;
  size: number;
  total: number;
  change: (page: number) => void;
}) {
  return (
    <div className="button-row">
      <p>
        {total} records · Page {page + 1}
      </p>
      <button
        className="secondary"
        disabled={page === 0}
        onClick={() => change(page - 1)}
      >
        Previous
      </button>
      <button
        className="secondary"
        disabled={(page + 1) * size >= total}
        onClick={() => change(page + 1)}
      >
        Next
      </button>
    </div>
  );
}
export function DefinitionOptions({
  definitions,
  kind,
}: {
  definitions: Definition[] | undefined;
  kind: string;
}) {
  return definitions
    ?.filter((d) => d.kind === kind && d.status === "ACTIVE" && d.enabled)
    .map((d) => (
      <option key={d.versionId} value={d.versionId}>
        {d.name} · v{d.version}
      </option>
    ));
}
