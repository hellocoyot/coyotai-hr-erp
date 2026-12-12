import type { ReactNode } from "react";
import type {
  Basic,
  Personal,
  Employment,
  Masters,
  Address,
  Contact,
  Employee,
} from "./types";

export function Field({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <label className="form-field">
      <span>{label}</span>
      {children}
    </label>
  );
}
export function BasicFields({
  value,
  onChange,
}: {
  value: Basic;
  onChange: (v: Basic) => void;
}) {
  return (
    <div className="form-grid">
      {(
        [
          "firstName",
          "middleName",
          "lastName",
          "displayName",
          "workEmail",
          "workPhone",
        ] as const
      ).map((key, i) => (
        <Field
          key={key}
          label={
            [
              "First name *",
              "Middle name",
              "Last name *",
              "Display name",
              "Work email",
              "Work phone",
            ][i]
          }
        >
          <input
            required={key === "firstName" || key === "lastName"}
            type={key === "workEmail" ? "email" : "text"}
            maxLength={
              key === "workEmail"
                ? 254
                : key === "workPhone"
                  ? 30
                  : key === "displayName"
                    ? 250
                    : 100
            }
            value={value[key]}
            onChange={(e) => onChange({ ...value, [key]: e.target.value })}
          />
        </Field>
      ))}
    </div>
  );
}
export function PersonalFields({
  value,
  onChange,
}: {
  value: Personal;
  onChange: (v: Personal) => void;
}) {
  return (
    <div className="form-grid">
      {(
        [
          "dateOfBirth",
          "gender",
          "personalEmail",
          "mobileNumber",
          "alternateMobile",
          "nationality",
          "qualification",
          "previousEmployer",
        ] as const
      ).map((key, i) => (
        <Field
          key={key}
          label={
            [
              "Date of birth",
              "Gender (optional)",
              "Personal email",
              "Mobile number",
              "Alternate mobile",
              "Nationality",
              "Highest qualification",
              "Previous employer",
            ][i]
          }
        >
          <input
            type={
              key === "dateOfBirth"
                ? "date"
                : key === "personalEmail"
                  ? "email"
                  : "text"
            }
            maxLength={
              key === "personalEmail"
                ? 254
                : key === "qualification" || key === "previousEmployer"
                  ? 200
                  : 100
            }
            value={value[key] ?? ""}
            onChange={(e) =>
              onChange({ ...value, [key]: e.target.value || null })
            }
          />
        </Field>
      ))}
      <Field label="Previous experience (months)">
        <input
          type="number"
          min="0"
          value={value.previousExperienceMonths ?? ""}
          onChange={(e) =>
            onChange({
              ...value,
              previousExperienceMonths: e.target.value
                ? Number(e.target.value)
                : null,
            })
          }
        />
      </Field>
    </div>
  );
}
export function EmploymentFields({
  value,
  onChange,
  masters,
  managers = [],
  managerSearch = "",
  onManagerSearch,
}: {
  value: Employment;
  onChange: (v: Employment) => void;
  masters: Masters;
  managers?: Employee[];
  managerSearch?: string;
  onManagerSearch?: (value: string) => void;
}) {
  const specs = [
    ["legalEntityId", "Legal entity", "legal-entities"],
    ["branchId", "Branch", "branches"],
    ["departmentId", "Department", "departments"],
    ["designationId", "Designation", "designations"],
    ["jobGradeId", "Job grade (optional)", "job-grades"],
    ["workLocationId", "Work location", "work-locations"],
    ["employmentTypeId", "Employment type", "employment-types"],
    ["employeeCategoryId", "Category (optional)", "employee-categories"],
  ] as const;
  return (
    <div className="form-grid">
      {specs.map(([key, label, kind]) => (
        <Field key={key} label={label}>
          <select
            required={!["jobGradeId", "employeeCategoryId"].includes(key)}
            value={value[key] ?? ""}
            onChange={(e) => {
              const next = { ...value, [key]: e.target.value || null };
              if (key === "legalEntityId") {
                next.branchId = "";
                next.workLocationId = "";
              }
              if (key === "branchId") next.workLocationId = "";
              onChange(next as Employment);
            }}
          >
            <option value="">Select {label.toLowerCase()}</option>
            {masters[kind]
              .filter((m) =>
                kind === "branches"
                  ? m.details.legal_entity_id === value.legalEntityId
                  : kind === "work-locations"
                    ? m.details.branch_id === value.branchId
                    : true,
              )
              .map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
          </select>
        </Field>
      ))}
      <Field label="Date of joining *">
        <input
          type="date"
          required
          value={value.joiningDate}
          onChange={(e) => onChange({ ...value, joiningDate: e.target.value })}
        />
      </Field>
      <Field label="Employment status">
        <select
          value={value.status}
          onChange={(e) => onChange({ ...value, status: e.target.value })}
        >
          {[
            "PRE_JOINING",
            "ACTIVE",
            "NOTICE_PERIOD",
            "EXITED",
            "CANCELLED",
          ].map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
      </Field>
      <Field label="Probation status">
        <select
          value={value.probationStatus}
          onChange={(e) =>
            onChange({ ...value, probationStatus: e.target.value })
          }
        >
          {["NOT_APPLICABLE", "ON_PROBATION", "CONFIRMED"].map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
      </Field>
      <Field label="Probation end date">
        <input
          type="date"
          value={value.probationEndDate ?? ""}
          onChange={(e) =>
            onChange({ ...value, probationEndDate: e.target.value || null })
          }
        />
      </Field>
      <Field label="Confirmation date">
        <input
          type="date"
          required={value.probationStatus === "CONFIRMED"}
          value={value.confirmationDate ?? ""}
          onChange={(e) =>
            onChange({ ...value, confirmationDate: e.target.value || null })
          }
        />
      </Field>
      <Field label="Reporting manager (optional)">
        {onManagerSearch && (
          <input
            aria-label="Search reporting managers"
            placeholder="Search manager name or employee code"
            value={managerSearch}
            onChange={(e) => onManagerSearch(e.target.value)}
          />
        )}
        <select
          value={value.reportingManagerId ?? ""}
          onChange={(e) =>
            onChange({ ...value, reportingManagerId: e.target.value || null })
          }
        >
          <option value="">No reporting manager</option>
          {managers
            .filter(
              (e) =>
                e.legalEntityId === value.legalEntityId &&
                e.employmentStatus === "ACTIVE" &&
                e.recordStatus === "ACTIVE",
            )
            .map((m) => (
              <option key={m.id} value={m.id}>
                {m.displayName} · {m.employeeCode}
              </option>
            ))}
        </select>
        <small>
          Search by name or code. Results include only authorized active
          employees in this legal entity.
        </small>
      </Field>
    </div>
  );
}
export function ContactFields({
  addresses,
  contacts,
  onAddresses,
  onContacts,
  addressEditable = true,
  emergencyEditable = true,
}: {
  addresses: Address[];
  contacts: Contact[];
  onAddresses: (v: Address[]) => void;
  onContacts: (v: Contact[]) => void;
  addressEditable?: boolean;
  emergencyEditable?: boolean;
}) {
  const current = addresses.find((a) => a.type === "CURRENT") ?? {
    type: "CURRENT" as const,
    line1: "",
    line2: "",
    city: "",
    state: "",
    postalCode: "",
    country: "IN",
  };
  const emergency = contacts[0] ?? {
    name: "",
    relationship: "",
    mobile: "",
    alternate: "",
    primary: true,
  };
  return (
    <>
      <h3>Current address (optional)</h3>
      <div className="form-grid">
        {(
          ["line1", "line2", "city", "state", "postalCode", "country"] as const
        ).map((key, i) => (
          <Field
            key={key}
            label={
              [
                "Address line 1",
                "Address line 2",
                "City",
                "State / region",
                "Postal code",
                "Country code",
              ][i]
            }
          >
            <input
              value={current[key]}
              disabled={!addressEditable}
              maxLength={key === "country" ? 2 : 250}
              onChange={(e) =>
                onAddresses([
                  { ...current, [key]: e.target.value },
                  ...addresses.filter((a) => a.type !== "CURRENT"),
                ])
              }
            />
          </Field>
        ))}
      </div>
      <label className="check-label">
        <input
          type="checkbox"
          checked={addresses.some((a) => a.type === "PERMANENT")}
          disabled={!addressEditable}
          onChange={(e) =>
            onAddresses(
              e.target.checked
                ? [current, { ...current, type: "PERMANENT" }]
                : [current],
            )
          }
        />
        Copy current address as permanent address
      </label>
      <h3>Emergency contact (optional)</h3>
      <div className="form-grid">
        {(["name", "relationship", "mobile", "alternate"] as const).map(
          (key, i) => (
            <Field
              key={key}
              label={
                [
                  "Contact name",
                  "Relationship",
                  "Mobile number",
                  "Alternate number",
                ][i]
              }
            >
              <input
                value={emergency[key]}
                disabled={!emergencyEditable}
                maxLength={
                  key === "name" ? 200 : key === "relationship" ? 100 : 30
                }
                onChange={(e) =>
                  onContacts([{ ...emergency, [key]: e.target.value }])
                }
              />
            </Field>
          ),
        )}
      </div>
    </>
  );
}
