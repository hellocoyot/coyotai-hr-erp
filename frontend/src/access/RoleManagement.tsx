import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";

type Role = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  status: string;
  version: number;
  system: boolean;
  holders: number;
  permissions: string[];
};
type Permission = { code: string; module: string };

const moduleNames: Record<string, string> = {
  identity: "Access control",
  ess: "Employee self-service",
  hr: "HR documents",
};
const moduleName = (module: string) =>
  moduleNames[module] ?? module.charAt(0).toUpperCase() + module.slice(1);
function permissionLabel(code: string) {
  const text = code.split(".").slice(1).join(" ") || code;
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export function RoleManagement({ tenantId, permissions }: PeopleProps) {
  const base = `/api/v1/tenant/${tenantId}/access`;
  const cache = useQueryClient();
  const canManage = permissions.has("access.manage");
  const roles = useQuery({
    queryKey: ["roles", tenantId],
    queryFn: () => api<Role[]>(`${base}/roles`),
  });
  const catalog = useQuery({
    queryKey: ["permission-catalog", tenantId],
    queryFn: () => api<Permission[]>(`${base}/permission-catalog`),
  });
  const [editing, setEditing] = useState<Role | null | undefined>();
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [status, setStatus] = useState("ACTIVE");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const readOnly = !canManage || !!editing?.system;

  function open(role: Role | null) {
    save.reset();
    setEditing(role);
    setCode(role?.code ?? "");
    setName(role?.name ?? "");
    setDescription(role?.description ?? "");
    setStatus(role?.status ?? "ACTIVE");
    setSelected(new Set(role?.permissions ?? []));
  }
  // A person can only hand out rights they hold themselves (the server enforces this too).
  const grantable = (p: string) =>
    !readOnly && (permissions.has(p) || !!editing?.permissions.includes(p));
  function toggle(p: string) {
    const next = new Set(selected);
    if (next.has(p)) next.delete(p);
    else next.add(p);
    setSelected(next);
  }
  function setModule(items: Permission[], on: boolean) {
    const next = new Set(selected);
    for (const item of items) {
      if (!grantable(item.code)) continue;
      if (on) next.add(item.code);
      else next.delete(item.code);
    }
    setSelected(next);
  }
  const save = useMutation({
    mutationFn: () =>
      writeApi<Role>(
        `${base}/roles${editing ? `/${editing.id}` : ""}`,
        {
          code,
          name,
          description,
          status,
          version: editing?.version ?? 0,
          permissions: [...selected].sort(),
        },
        editing ? "PUT" : "POST",
      ),
    onSuccess: async () => {
      setEditing(undefined);
      await cache.invalidateQueries({ queryKey: ["roles", tenantId] });
      await cache.invalidateQueries({ queryKey: ["permissions", tenantId] });
    },
  });

  const groups = new Map<string, Permission[]>();
  for (const item of catalog.data ?? []) {
    groups.set(item.module, [...(groups.get(item.module) ?? []), item]);
  }

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ACCESS</div>
          <h1>Roles and permissions</h1>
          <p className="intro">
            A role is a named set of permissions. Create the roles your
            organization needs, such as Manager or Branch HR.
          </p>
        </div>
        {canManage && (
          <button className="primary" onClick={() => open(null)}>
            Add role
          </button>
        )}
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
              ? editing.system
                ? "View role"
                : canManage
                  ? "Edit role"
                  : "View role"
              : "Add role"}
          </h2>
          {editing?.system && (
            <p className="role-note">
              This is the built-in administrator role. It cannot be changed, so
              your organization always keeps an administrator.
            </p>
          )}
          <div className="form-grid">
            <Field label="Code *">
              <input
                required
                pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
                maxLength={40}
                disabled={!!editing}
                value={code}
                onChange={(e) => setCode(e.target.value.toUpperCase())}
              />
            </Field>
            <Field label="Name *">
              <input
                required
                maxLength={100}
                disabled={readOnly}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Description">
              <input
                maxLength={500}
                disabled={readOnly}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </Field>
            <Field label="Status">
              <select
                disabled={readOnly}
                value={status}
                onChange={(e) => setStatus(e.target.value)}
              >
                <option>ACTIVE</option>
                <option>INACTIVE</option>
              </select>
            </Field>
          </div>
          <h3>
            Permissions <span className="role-count">{selected.size} selected</span>
          </h3>
          {catalog.isPending ? (
            <Loading>Loading permissions…</Loading>
          ) : catalog.error ? (
            <ErrorState error={catalog.error} />
          ) : (
            <div className="permission-groups">
              {[...groups.entries()].map(([module, items]) => {
                const count = items.filter((i) => selected.has(i.code)).length;
                return (
                  <details key={module} open={count > 0 && !editing}>
                    <summary>
                      <span>{moduleName(module)}</span>
                      <span className="role-count">
                        {count} of {items.length}
                      </span>
                    </summary>
                    {!readOnly && (
                      <div className="permission-tools">
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setModule(items, true)}
                        >
                          Select all
                        </button>
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setModule(items, false)}
                        >
                          Clear
                        </button>
                      </div>
                    )}
                    <div className="permission-list">
                      {items.map((item) => (
                        <label
                          key={item.code}
                          className="permission-item"
                          title={
                            !readOnly && !grantable(item.code)
                              ? "You do not hold this permission, so you cannot grant it."
                              : item.code
                          }
                        >
                          <input
                            type="checkbox"
                            checked={selected.has(item.code)}
                            disabled={!grantable(item.code)}
                            onChange={() => toggle(item.code)}
                          />
                          <span>
                            {permissionLabel(item.code)}
                            <small>{item.code}</small>
                          </span>
                        </label>
                      ))}
                    </div>
                  </details>
                );
              })}
            </div>
          )}
          {save.error && (
            <ErrorState error={save.error} title="We couldn’t save this role" />
          )}
          <div className="form-actions">
            <button
              type="button"
              className="secondary"
              onClick={() => setEditing(undefined)}
            >
              {readOnly ? "Close" : "Cancel"}
            </button>
            {!readOnly && (
              <button className="primary" disabled={save.isPending}>
                Save role
              </button>
            )}
          </div>
        </form>
      )}
      <section className="panel">
        {roles.isPending ? (
          <Loading />
        ) : roles.error ? (
          <ErrorState error={roles.error} retry={() => roles.refetch()} />
        ) : !roles.data.length ? (
          <EmptyState title="No roles yet">
            Add a role to start choosing what people can do.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="stack-table">
              <thead>
                <tr>
                  <th>Role</th>
                  <th>Code</th>
                  <th>Status</th>
                  <th>Users</th>
                  <th>Permissions</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {roles.data.map((role) => (
                  <tr key={role.id}>
                    <td data-label="Role">
                      {role.name}
                      {role.system && <span className="role-badge">Built-in</span>}
                    </td>
                    <td data-label="Code">{role.code}</td>
                    <td data-label="Status">
                      <Status value={role.status} />
                    </td>
                    <td data-label="Users">{role.holders}</td>
                    <td data-label="Permissions">{role.permissions.length}</td>
                    <td data-label="Action">
                      <button
                        className="text-button"
                        onClick={() => open(role)}
                      >
                        {canManage && !role.system ? "Edit" : "View"}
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
