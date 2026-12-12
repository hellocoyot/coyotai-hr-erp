import { useQuery } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router-dom";
import { Plus, Search, Users, Download } from "lucide-react";
import { api, downloadCsv } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { employeeBase, useMasters, formatDate } from "./api";
import type { Employee, Page, Summary, PeopleProps } from "./types";
import { useState } from "react";

export function EmployeeDirectory({ tenantId, permissions }: PeopleProps) {
  const [params, setParams] = useSearchParams();
  const [exportError, setExportError] = useState<Error | null>(null);
  const masters = useMasters(tenantId);
  const query = params.toString();
  const employees = useQuery({
    queryKey: ["employees", tenantId, query],
    queryFn: () => api<Page<Employee>>(`${employeeBase(tenantId)}?${query}`),
  });
  const summary = useQuery({
    queryKey: ["employee-summary", tenantId],
    queryFn: () => api<Summary>(`${employeeBase(tenantId)}/summary`),
  });
  function filter(key: string, value: string) {
    const next = new URLSearchParams(params);
    value ? next.set(key, value) : next.delete(key);
    if (key !== "page") next.delete("page");
    setParams(next, { replace: true });
  }
  async function download() {
    try {
      setExportError(null);
      await downloadCsv(
        `${employeeBase(tenantId)}/export?${query}`,
        "employees.csv",
      );
    } catch (e) {
      setExportError(e as Error);
    }
  }
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">PEOPLE</div>
          <h1>Employees</h1>
          <p className="intro">
            Manage employee records, employment details, and organizational
            assignments.
          </p>
        </div>
        <div className="button-row">
          {permissions.has("employee.export.execute") &&
            permissions.has("employee.report.view") && (
              <button className="secondary" onClick={download}>
                <Download size={16} />
                Export CSV
              </button>
            )}
          {permissions.has("employee.profile.create") && (
            <Link className="primary button" to="/people/employees/new">
              <Plus size={17} />
              Add employee
            </Link>
          )}
        </div>
      </div>
      {summary.isPending ? (
        <Loading>Loading employee summary…</Loading>
      ) : summary.error ? (
        <ErrorState error={summary.error} />
      ) : (
        <div className="people-metrics">
          {[
            ["Total employees", summary.data.total],
            ["Active", summary.data.active],
            ["On probation", summary.data.probation],
            ["On notice", summary.data.notice],
            ["Inactive / exited", summary.data.inactive],
          ].map(([label, value]) => (
            <article className="metric" key={label}>
              <span>{label}</span>
              <strong>{value}</strong>
            </article>
          ))}
        </div>
      )}
      {exportError && <ErrorState error={exportError} />}
      <section className="panel">
        <div className="filter-bar">
          <label className="search-control">
            <Search size={17} />
            <input
              aria-label="Search employees"
              placeholder="Search name, code or work email"
              maxLength={200}
              value={params.get("search") ?? ""}
              onChange={(e) => filter("search", e.target.value)}
            />
          </label>
          {(
            [
              "legal-entities",
              "branches",
              "departments",
              "designations",
              "employment-types",
            ] as const
          ).map((kind, index) => (
            <label key={kind}>
              <span className="sr-only">{kind.replaceAll("-", " ")}</span>
              <select
                value={
                  params.get(
                    [
                      "legalEntityId",
                      "branchId",
                      "departmentId",
                      "designationId",
                      "employmentTypeId",
                    ][index],
                  ) ?? ""
                }
                onChange={(e) =>
                  filter(
                    [
                      "legalEntityId",
                      "branchId",
                      "departmentId",
                      "designationId",
                      "employmentTypeId",
                    ][index],
                    e.target.value,
                  )
                }
              >
                <option value="">All {kind.replaceAll("-", " ")}</option>
                {masters.data?.[kind].map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </label>
          ))}
          <select
            aria-label="Employment status"
            value={params.get("status") ?? ""}
            onChange={(e) => filter("status", e.target.value)}
          >
            <option value="">All employment statuses</option>
            {[
              "PRE_JOINING",
              "ACTIVE",
              "NOTICE_PERIOD",
              "EXITED",
              "CANCELLED",
            ].map((status) => (
              <option key={status}>{status}</option>
            ))}
          </select>
          <select
            aria-label="Record status"
            value={params.get("recordStatus") ?? ""}
            onChange={(e) => filter("recordStatus", e.target.value)}
          >
            <option value="">All records</option>
            <option>ACTIVE</option>
            <option>DRAFT</option>
            <option>INACTIVE</option>
          </select>
          <button className="text-button" onClick={() => setParams({})}>
            Clear filters
          </button>
        </div>
        {masters.error && <ErrorState error={masters.error} />}
        {employees.isPending ? (
          <Loading>Loading employees…</Loading>
        ) : employees.error ? (
          <ErrorState
            error={employees.error}
            retry={() => employees.refetch()}
          />
        ) : employees.data.items.length === 0 ? (
          <EmptyState title="No employees found">
            {params.size
              ? "Try adjusting the filters."
              : "Create your first employee to start building your directory."}
          </EmptyState>
        ) : (
          <div className="table-wrap people-table">
            <table>
              <thead>
                <tr>
                  <th>
                    <button
                      onClick={() => {
                        filter("sort", "name");
                      }}
                      className="sort-button"
                    >
                      Employee
                    </button>
                  </th>
                  <th>Organization</th>
                  <th>Reporting manager</th>
                  <th>
                    <button
                      className="sort-button"
                      onClick={() => filter("sort", "joiningDate")}
                    >
                      Joined
                    </button>
                  </th>
                  <th>Type</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {employees.data.items.map((e) => (
                  <tr key={e.id}>
                    <td>
                      <Link
                        to={`/people/employees/${e.id}`}
                        className="employee-link"
                        state={{ directorySearch: query }}
                      >
                        <span className="avatar">
                          {e.firstName[0]}
                          {e.lastName[0]}
                        </span>
                        <span>
                          <strong>{e.displayName}</strong>
                          <small>
                            {e.employeeCode} ·{" "}
                            {e.designation ?? "Draft registration"}
                          </small>
                        </span>
                      </Link>
                    </td>
                    <td>
                      {e.department ?? "—"}
                      <small>{e.branch ?? "—"}</small>
                    </td>
                    <td>{e.reportingManager ?? "—"}</td>
                    <td>{formatDate(e.joiningDate)}</td>
                    <td>{e.employmentType ?? "—"}</td>
                    <td>
                      <Status
                        value={
                          e.recordStatus === "DRAFT"
                            ? "DRAFT"
                            : e.recordStatus === "INACTIVE"
                              ? "INACTIVE"
                              : (e.employmentStatus ?? "DRAFT")
                        }
                      />
                      {e.probationStatus === "ON_PROBATION" && (
                        <small>On probation</small>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {employees.data && (
          <div className="pagination">
            <span>
              {employees.data.total} records · Page {employees.data.page + 1}
            </span>
            <div className="button-row">
              <label>
                Order{" "}
                <select
                  aria-label="Sort direction"
                  value={params.get("direction") ?? "asc"}
                  onChange={(e) => filter("direction", e.target.value)}
                >
                  <option value="asc">Ascending</option>
                  <option value="desc">Descending</option>
                </select>
              </label>
              <button
                className="secondary"
                disabled={employees.data.page === 0}
                onClick={() => filter("page", String(employees.data.page - 1))}
              >
                Previous
              </button>
              <button
                className="secondary"
                disabled={
                  (employees.data.page + 1) * employees.data.size >=
                  employees.data.total
                }
                onClick={() => filter("page", String(employees.data.page + 1))}
              >
                Next
              </button>
            </div>
          </div>
        )}
      </section>
      <div className="development-note">
        <Users size={15} /> Employee records and login accounts are independent.
        Drafts are excluded from active employee counts.
      </div>
    </>
  );
}
