import type { Employee } from "./types";
import { Status } from "../components";
import { formatDate } from "./api";

export function EmployeeIdentityHeader({
  employee: e,
}: {
  employee: Employee;
}) {
  return (
    <div className="profile-hero">
      <span className="avatar large">
        {e.firstName[0]}
        {e.lastName[0]}
      </span>
      <div>
        <div className="eyebrow">{e.employeeCode}</div>
        <h1>{e.displayName}</h1>
        <p>
          {e.designation ?? "Draft registration"}
          {e.department && ` · ${e.department}`}
          {e.branch && ` · ${e.branch}`}
        </p>
        <span>
          {e.workEmail ?? "No work email"} · Joined {formatDate(e.joiningDate)}
        </span>
      </div>
      <Status
        value={
          e.recordStatus === "ACTIVE"
            ? (e.employmentStatus ?? "ACTIVE")
            : e.recordStatus
        }
      />
    </div>
  );
}
export function EmployeeEmploymentFacts({
  employee: e,
}: {
  employee: Employee;
}) {
  return (
    <dl className="profile-details">
      {Object.entries({
        "Legal entity": e.legalEntity,
        Branch: e.branch,
        Department: e.department,
        Designation: e.designation,
        "Work location": e.workLocation,
        "Reporting manager":
          e.reportingManager ??
          (e.reportingManagerId ? "Assigned by HR" : null),
        "Employment type": e.employmentType,
        "Employment status": e.employmentStatus,
        Probation: e.probationStatus,
        "Joining date": formatDate(e.joiningDate),
      }).map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value || "—"}</dd>
        </div>
      ))}
    </dl>
  );
}
