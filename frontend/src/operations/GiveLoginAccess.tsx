import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading } from "../components";
import { employeeBase } from "../people/api";
import { Field } from "../people/EmployeeForms";

type Role = {
  id: string;
  code: string;
  name: string;
  status: string;
  system: boolean;
  permissions: string[];
};
export type LoginResult = {
  membershipId: string;
  displayName: string;
  loginName: string;
  temporaryPassword: string;
  accessScope: string;
};

/** Creates the login for an employee: the person gets a username, a one-time password and the chosen roles. */
export function GiveLoginAccess({
  tenantId,
  employeeId,
  defaultEmail,
  permissions,
  onCreated,
}: {
  tenantId: string;
  employeeId: string;
  defaultEmail: string;
  permissions: Set<string>;
  onCreated: (result: LoginResult) => void;
}) {
  const cache = useQueryClient();
  const roles = useQuery({
    queryKey: ["roles", tenantId],
    queryFn: () => api<Role[]>(`/api/v1/tenant/${tenantId}/access/roles`),
  });
  const [open, setOpen] = useState(false);
  const [email, setEmail] = useState(defaultEmail);
  const [scope, setScope] = useState("OWN");
  const [selected, setSelected] = useState<Set<string>>(new Set());

  // You can only give a role whose permissions you all hold yourself (the server enforces this too).
  const grantable = (role: Role) =>
    role.status === "ACTIVE" && role.permissions.every((p) => permissions.has(p));
  const why = (role: Role) =>
    role.status !== "ACTIVE"
      ? "This role is inactive."
      : !grantable(role)
        ? "This role has permissions you do not hold, so you cannot give it."
        : role.code;
  function toggle(id: string) {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelected(next);
  }
  const create = useMutation({
    mutationFn: () =>
      writeApi<LoginResult>(`${employeeBase(tenantId)}/${employeeId}/login-access`, {
        email: email.trim(),
        roleIds: [...selected],
        accessScope: scope,
      }),
    onSuccess: async (result) => {
      onCreated(result);
      create.reset();
      await cache.invalidateQueries({ queryKey: ["employee-links", tenantId, employeeId] });
      await cache.invalidateQueries({ queryKey: ["membership-directory", tenantId] });
      await cache.invalidateQueries({ queryKey: ["members", tenantId] });
      await cache.invalidateQueries({ queryKey: ["roles", tenantId] });
    },
  });

  if (!open)
    return (
      <div className="button-row">
        <button className="primary" onClick={() => setOpen(true)}>
          Give login access
        </button>
      </div>
    );
  return (
    <form
      className="login-access-form"
      onSubmit={(event) => {
        event.preventDefault();
        create.mutate();
      }}
    >
      <h3>Give login access</h3>
      <p className="form-hint">
        Creates a login for this employee. You will see a one-time temporary
        password to pass on; the person must choose their own password the
        first time they sign in.
      </p>
      <div className="form-grid">
        <Field label="Login email *">
          <input
            required
            type="email"
            maxLength={254}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </Field>
        <Field label="Data access">
          <select value={scope} onChange={(event) => setScope(event.target.value)}>
            <option value="OWN">Own records only (normal employee)</option>
            <option value="TENANT">Whole company (administrators)</option>
          </select>
        </Field>
      </div>
      <h4>Roles *</h4>
      {roles.isPending ? (
        <Loading>Loading roles…</Loading>
      ) : roles.error ? (
        <ErrorState error={roles.error} />
      ) : (
        <div className="permission-list">
          {roles.data.map((role) => (
            <label key={role.id} className="permission-item" title={why(role)}>
              <input
                type="checkbox"
                checked={selected.has(role.id)}
                disabled={!grantable(role)}
                onChange={() => toggle(role.id)}
              />
              <span>
                {role.name}
                {role.system && <span className="role-badge">Built-in</span>}
                <small>
                  {role.code} · {role.permissions.length}{" "}
                  {role.permissions.length === 1 ? "permission" : "permissions"}
                  {role.status !== "ACTIVE" ? " · inactive" : ""}
                </small>
              </span>
            </label>
          ))}
        </div>
      )}
      {create.error && (
        <ErrorState error={create.error} title="We couldn’t create the login" />
      )}
      <div className="form-actions">
        <button
          type="button"
          className="secondary"
          disabled={create.isPending}
          onClick={() => setOpen(false)}
        >
          Cancel
        </button>
        <button
          className="primary"
          disabled={create.isPending || !email.trim() || selected.size === 0}
        >
          {create.isPending ? "Creating…" : "Create login"}
        </button>
      </div>
    </form>
  );
}

/** Shows the one-time temporary password. It lives only in this component's state and is never stored. */
export function CredentialNotice({
  result,
  onDone,
}: {
  result: LoginResult;
  onDone: () => void;
}) {
  const [copied, setCopied] = useState("");
  async function copy(label: string, text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(label);
    } catch {
      setCopied("");
    }
  }
  return (
    <div className="credential-box" role="status">
      <h3>Login created for {result.displayName}</h3>
      <p>
        Give these details to the person. They sign in at{" "}
        <strong>{window.location.origin}</strong> and must choose a new
        password the first time.
      </p>
      <dl>
        <div>
          <dt>Username</dt>
          <dd>
            <code>{result.loginName}</code>
            <button type="button" className="text-button" onClick={() => copy("user", result.loginName)}>
              {copied === "user" ? "Copied" : "Copy"}
            </button>
          </dd>
        </div>
        <div>
          <dt>Temporary password</dt>
          <dd>
            <code>{result.temporaryPassword}</code>
            <button type="button" className="text-button" onClick={() => copy("pass", result.temporaryPassword)}>
              {copied === "pass" ? "Copied" : "Copy"}
            </button>
          </dd>
        </div>
      </dl>
      <p className="role-note">
        This password is shown only once and is not saved anywhere in this
        system. If it is lost, the password must be reset in the sign-in system
        (Keycloak) by your system administrator.
      </p>
      <button className="primary" onClick={onDone}>
        I have noted these details
      </button>
    </div>
  );
}
