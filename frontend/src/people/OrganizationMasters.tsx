import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { base, useMasters } from "./api";
import {
  masterKinds,
  type Master,
  type MasterKind,
  type PeopleProps,
} from "./types";
import { Field } from "./EmployeeForms";

export function OrganizationMasters({ tenantId, permissions }: PeopleProps) {
  const [kind, setKind] = useState<MasterKind>("legal-entities");
  const [editing, setEditing] = useState<Master | null | undefined>();
  const cache = useQueryClient();
  const masters = useMasters(tenantId);
  const records = useQuery({
    queryKey: ["master-directory", tenantId, kind],
    queryFn: () =>
      api<Master[]>(`${base(tenantId)}/organization/masters/${kind}`),
  });
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [status, setStatus] = useState("ACTIVE");
  const [details, setDetails] = useState<Record<string, string>>({});
  function open(master: Master | null) {
    setEditing(master);
    setCode(master?.code ?? "");
    setName(master?.name ?? "");
    setStatus(master?.status ?? "ACTIVE");
    setDetails(
      Object.fromEntries(
        Object.entries(master?.details ?? {})
          .filter(([, v]) => v != null)
          .map(([k, v]) => [k, String(v)]),
      ),
    );
  }
  const save = useMutation({
    mutationFn: () =>
      writeApi<Master>(
        `${base(tenantId)}/organization/masters/${kind}${editing ? `/${editing.id}` : ""}`,
        { code, name, status, version: editing?.version ?? 0, details },
        editing ? "PUT" : "POST",
      ),
    onSuccess: async () => {
      setEditing(undefined);
      await cache.invalidateQueries({
        queryKey: ["master-directory", tenantId, kind],
      });
      await cache.invalidateQueries({ queryKey: ["masters", tenantId] });
    },
  });
  const ref =
    kind === "branches"
      ? ["legal_entity_id", "Legal entity", "legal-entities"]
      : kind === "work-locations"
        ? ["branch_id", "Branch", "branches"]
        : kind === "departments"
          ? ["parent_id", "Parent department", "departments"]
          : kind === "designations"
            ? ["job_grade_id", "Job grade", "job-grades"]
            : null;
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ORGANIZATION</div>
          <h1>Organization masters</h1>
          <p className="intro">
            Define the structure used by employee assignments.
          </p>
        </div>
        {permissions.has("organization.manage") && (
          <button className="primary" onClick={() => open(null)}>
            Add master
          </button>
        )}
      </div>
      <div className="filter-bar">
        <label>
          Master type{" "}
          <select
            value={kind}
            onChange={(e) => {
              setKind(e.target.value as MasterKind);
              setEditing(undefined);
              save.reset();
            }}
          >
            {masterKinds.map((k) => (
              <option key={k} value={k}>
                {k.replaceAll("-", " ")}
              </option>
            ))}
          </select>
        </label>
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
            {editing ? "Edit" : "Add"} {kind.replaceAll("-", " ")}
          </h2>
          <div className="form-grid">
            <Field label="Code *">
              <input
                required
                pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
                maxLength={40}
                value={code}
                onChange={(e) => setCode(e.target.value.toUpperCase())}
              />
            </Field>
            <Field label="Name *">
              <input
                required
                maxLength={200}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Status">
              <select
                value={status}
                onChange={(e) => setStatus(e.target.value)}
              >
                <option>ACTIVE</option>
                <option>INACTIVE</option>
              </select>
            </Field>
            {ref && (
              <Field label={ref[1]}>
                <select
                  required={kind === "branches" || kind === "work-locations"}
                  value={details[ref[0]] ?? ""}
                  onChange={(e) =>
                    setDetails({ ...details, [ref[0]]: e.target.value })
                  }
                >
                  <option value="">Select {ref[1].toLowerCase()}</option>
                  {masters.data?.[ref[2] as MasterKind]
                    .filter((m) => m.id !== editing?.id)
                    .map((m) => (
                      <option key={m.id} value={m.id}>
                        {m.name}
                      </option>
                    ))}
                </select>
              </Field>
            )}
            {(kind === "legal-entities" || kind === "branches") && (
              <Field label="Country code">
                <input
                  pattern="[A-Z]{2}"
                  maxLength={2}
                  value={details.country ?? "IN"}
                  onChange={(e) =>
                    setDetails({
                      ...details,
                      country: e.target.value.toUpperCase(),
                    })
                  }
                />
              </Field>
            )}
            {kind === "job-grades" && (
              <Field label="Grade level">
                <input
                  type="number"
                  min="0"
                  value={details.grade_level ?? ""}
                  onChange={(e) =>
                    setDetails({ ...details, grade_level: e.target.value })
                  }
                />
              </Field>
            )}
          </div>
          {save.error && <ErrorState error={save.error} />}
          <div className="form-actions">
            <button
              type="button"
              className="secondary"
              onClick={() => setEditing(undefined)}
            >
              Cancel
            </button>
            <button className="primary" disabled={save.isPending}>
              Save master
            </button>
          </div>
        </form>
      )}
      <section className="panel">
        {records.isPending ? (
          <Loading />
        ) : records.error ? (
          <ErrorState error={records.error} />
        ) : !records.data.length ? (
          <EmptyState title="No masters configured">
            Add the organization records you need before registering employees.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Name</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {records.data.map((master) => (
                  <tr key={master.id}>
                    <td>{master.code}</td>
                    <td>{master.name}</td>
                    <td>
                      <Status value={master.status} />
                    </td>
                    <td>
                      {permissions.has("organization.manage") && (
                        <button
                          className="text-button"
                          onClick={() => open(master)}
                        >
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
