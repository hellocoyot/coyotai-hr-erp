import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import type { PeopleProps } from "../people/types";

type RoleRef = { id: string; code: string; name: string; status: string };
type Member = {
  id: string;
  name: string;
  status: string;
  accessScope: string;
  roles: RoleRef[];
};
const count = (n: number, word: string) => `${n} ${word}${n === 1 ? "" : "s"}`;
type Role = RoleRef & { permissions: string[]; system: boolean };

export function MemberRoles({ tenantId, permissions }: PeopleProps) {
  const base = `/api/v1/tenant/${tenantId}/access`;
  const cache = useQueryClient();
  const canManage = permissions.has("access.manage");
  const members = useQuery({
    queryKey: ["members", tenantId],
    queryFn: () => api<Member[]>(`${base}/members`),
  });
  const roles = useQuery({
    queryKey: ["roles", tenantId],
    queryFn: () => api<Role[]>(`${base}/roles`),
  });
  const [editing, setEditing] = useState<Member | undefined>();
  const [selected, setSelected] = useState<Set<string>>(new Set());

  function open(member: Member) {
    save.reset();
    setEditing(member);
    setSelected(new Set(member.roles.map((r) => r.id)));
  }
  function toggle(id: string) {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelected(next);
  }
  // A person can only give or take away a role whose rights they hold themselves
  // (the server enforces this too). Roles that are inactive cannot be newly given.
  const changeable = (role: Role) => {
    const had = !!editing?.roles.some((r) => r.id === role.id);
    if (!canManage || editing?.status !== "ACTIVE") return false;
    if (!had && role.status !== "ACTIVE") return false;
    return role.permissions.every((p) => permissions.has(p));
  };
  const reason = (role: Role) => {
    if (!role.permissions.every((p) => permissions.has(p)))
      return "This role has permissions you do not hold, so you cannot give or remove it.";
    if (role.status !== "ACTIVE") return "This role is inactive.";
    return role.code;
  };
  const save = useMutation({
    mutationFn: () =>
      writeApi<Member>(
        `${base}/members/${editing!.id}/roles`,
        { roleIds: [...selected] },
        "PUT",
      ),
    onSuccess: async () => {
      setEditing(undefined);
      await cache.invalidateQueries({ queryKey: ["members", tenantId] });
      await cache.invalidateQueries({ queryKey: ["roles", tenantId] });
      await cache.invalidateQueries({ queryKey: ["permissions", tenantId] });
    },
  });

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ACCESS</div>
          <h1>Users and roles</h1>
          <p className="intro">
            Choose which roles each person holds. What a person sees in the menu
            and can do in the system comes from their roles. New roles are made
            under Roles and permissions.
          </p>
        </div>
      </div>
      {editing && (
        <form
          className="panel form-panel"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate();
          }}
        >
          <h2>Roles for {editing.name}</h2>
          {editing.status !== "ACTIVE" && (
            <p className="role-note">
              This person is disabled, so roles cannot be changed.
            </p>
          )}
          {roles.isPending ? (
            <Loading>Loading roles…</Loading>
          ) : roles.error ? (
            <ErrorState error={roles.error} />
          ) : (
            <div className="permission-list">
              {roles.data.map((role) => (
                <label
                  key={role.id}
                  className="permission-item"
                  title={reason(role)}
                >
                  <input
                    type="checkbox"
                    checked={selected.has(role.id)}
                    disabled={!changeable(role)}
                    onChange={() => toggle(role.id)}
                  />
                  <span>
                    {role.name}
                    {role.system && <span className="role-badge">Built-in</span>}
                    <small>
                      {role.code} · {count(role.permissions.length, "permission")}
                      {role.status !== "ACTIVE" ? " · inactive" : ""}
                    </small>
                  </span>
                </label>
              ))}
            </div>
          )}
          {save.error && (
            <ErrorState error={save.error} title="We couldn’t save these roles" />
          )}
          <div className="form-actions">
            <button
              type="button"
              className="secondary"
              onClick={() => setEditing(undefined)}
            >
              {canManage ? "Cancel" : "Close"}
            </button>
            {canManage && editing.status === "ACTIVE" && (
              <button className="primary" disabled={save.isPending}>
                Save roles
              </button>
            )}
          </div>
        </form>
      )}
      <section className="panel">
        {members.isPending ? (
          <Loading />
        ) : members.error ? (
          <ErrorState error={members.error} retry={() => members.refetch()} />
        ) : !members.data.length ? (
          <EmptyState title="No people yet">
            People appear here after they have a login for this organization.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="stack-table">
              <thead>
                <tr>
                  <th>Person</th>
                  <th>Status</th>
                  <th>Roles</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {members.data.map((member) => (
                  <tr key={member.id}>
                    <td data-label="Person">{member.name}</td>
                    <td data-label="Status">
                      <Status value={member.status} />
                    </td>
                    <td data-label="Roles">
                      {member.roles.length
                        ? member.roles.map((r) => r.name).join(", ")
                        : "No role"}
                    </td>
                    <td data-label="Action">
                      <button
                        className="text-button"
                        onClick={() => open(member)}
                      >
                        {canManage ? "Change roles" : "View"}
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
