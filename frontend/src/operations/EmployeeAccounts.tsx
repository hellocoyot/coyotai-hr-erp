import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { Loading, ErrorState, EmptyState, Status } from "../components";
import { base, employeeBase } from "../people/api";
import type { Member } from "./types";
import { CredentialNotice, GiveLoginAccess, type LoginResult } from "./GiveLoginAccess";
type AccountLink = {
  id: string;
  membershipId: string;
  name: string;
  status: string;
};
export function EmployeeAccounts({
  tenantId,
  employeeId,
  permissions,
  defaultEmail,
}: {
  tenantId: string;
  employeeId: string;
  permissions: Set<string>;
  defaultEmail: string;
}) {
  const [selected, setSelected] = useState("");
  const [created, setCreated] = useState<LoginResult | null>(null);
  const canCreateLogin =
    permissions.has("employee.account.manage") && permissions.has("access.manage");
  const cache = useQueryClient();
  const path = `${employeeBase(tenantId)}/${employeeId}/account-links`;
  const links = useQuery({
    queryKey: ["employee-links", tenantId, employeeId],
    queryFn: () => api<AccountLink[]>(path),
  });
  const members = useQuery({
    queryKey: ["membership-directory", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const change = useMutation({
    mutationFn: async ({ revoke }: { revoke?: string }) => {
      if (revoke) await writeApi<void>(`${path}/${revoke}/revoke`, {});
      else await writeApi<AccountLink>(path, { membershipId: selected });
    },
    onSuccess: async () => {
      setSelected("");
      await cache.invalidateQueries({
        queryKey: ["employee-links", tenantId, employeeId],
      });
      await cache.invalidateQueries({ queryKey: ["ess-profile", tenantId] });
    },
  });
  return (
    <div className="form-panel">
      <h2>Login access</h2>
      {created && (
        <CredentialNotice result={created} onDone={() => setCreated(null)} />
      )}
      {links.isPending || members.isPending ? (
        <Loading />
      ) : links.error || members.error ? (
        <ErrorState error={(links.error ?? members.error)!} />
      ) : (
        <>
          {!links.data.length ? (
            <EmptyState title="No linked account">
              The employee record exists independently of application access.
            </EmptyState>
          ) : (
            <ul className="account-list">
              {links.data.map((link) => (
                <li key={link.id}>
                  <div>
                    <strong>{link.name}</strong>
                    <Status value={link.status} />
                  </div>
                  {link.status === "ACTIVE" && (
                    <button
                      className="secondary"
                      disabled={change.isPending}
                      onClick={() => change.mutate({ revoke: link.id })}
                    >
                      Revoke link
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
          {canCreateLogin && !links.data.some((l) => l.status === "ACTIVE") && (
            <GiveLoginAccess
              tenantId={tenantId}
              employeeId={employeeId}
              defaultEmail={defaultEmail}
              permissions={permissions}
              onCreated={setCreated}
            />
          )}
          {!links.data.some((l) => l.status === "ACTIVE") && (
            <p className="form-hint">
              {canCreateLogin ? "Or link" : "Link"} an existing authorized user
              in this organization. This does not create a login, enable an
              account or grant additional roles.
            </p>
          )}
          {!links.data.some((l) => l.status === "ACTIVE") && (
            <form
              className="button-row"
              onSubmit={(event) => {
                event.preventDefault();
                change.mutate({});
              }}
            >
              <label className="form-field">
                <span>Existing organization user</span>
                <select
                  required
                  value={selected}
                  onChange={(event) => setSelected(event.target.value)}
                >
                  <option value="">Select an active user</option>
                  {members.data.map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.name}
                    </option>
                  ))}
                </select>
              </label>
              <button
                className="primary"
                disabled={change.isPending || !selected}
              >
                Link account
              </button>
            </form>
          )}
        </>
      )}
      {change.error && <ErrorState error={change.error} />}
    </div>
  );
}
