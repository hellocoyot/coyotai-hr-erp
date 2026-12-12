import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate } from "react-router-dom";
import { api } from "../api";
import { ErrorState, Loading } from "../components";
import {
  BasicFields,
  PersonalFields,
  EmploymentFields,
  ContactFields,
} from "./EmployeeForms";
import { createEmployee, employeeBase, useMasters } from "./api";
import {
  emptyBasic,
  emptyPersonal,
  emptyEmployment,
  type Registration,
  type PeopleProps,
  type Employee,
  type Page,
} from "./types";

export function EmployeeWizard({ tenantId, permissions }: PeopleProps) {
  const [step, setStep] = useState(0);
  const [body, setBody] = useState<Registration>(() => ({
    requestKey: crypto.randomUUID(),
    draft: false,
    basic: { ...emptyBasic },
    personal: { ...emptyPersonal },
    employment: { ...emptyEmployment },
    addresses: [],
    contacts: [],
    manualCode: null,
  }));
  const masters = useMasters(tenantId);
  const cache = useQueryClient();
  const navigate = useNavigate();
  const [managerSearch, setManagerSearch] = useState("");
  const managers = useQuery({
    queryKey: ["manager-options", tenantId, managerSearch],
    queryFn: () =>
      api<Page<Employee>>(
        `${employeeBase(tenantId)}?size=100&status=ACTIVE&recordStatus=ACTIVE&search=${encodeURIComponent(managerSearch)}`,
      ),
  });
  const codes = useQuery({
    queryKey: ["code-settings", tenantId],
    queryFn: () =>
      api<{ prefix: string; padding: number; manualAllowed: boolean }>(
        `${employeeBase(tenantId)}/code-settings`,
      ),
  });
  const save = useMutation({
    mutationFn: (draft: boolean) =>
      createEmployee(tenantId, {
        ...body,
        draft,
        employment: draft ? null : body.employment,
        draftEmployment: draft
          ? Object.fromEntries(
              Object.entries(body.employment ?? {}).map(([key, value]) => [
                key,
                String(value ?? ""),
              ]),
            )
          : undefined,
        personal: permissions.has("employee.personal.update")
          ? body.personal
          : null,
        addresses: permissions.has("employee.personal.update")
          ? body.addresses.filter((a) => a.line1.trim())
          : [],
        contacts: permissions.has("employee.personal.update")
          ? body.contacts.filter((c) => c.name.trim() || c.mobile.trim())
          : [],
      }),
    onSuccess: async (employee) => {
      await cache.invalidateQueries({ queryKey: ["employees", tenantId] });
      await cache.invalidateQueries({
        queryKey: ["employee-summary", tenantId],
      });
      navigate(`/people/employees/${employee.id}`);
    },
  });
  if (masters.isPending)
    return <Loading>Loading organization masters…</Loading>;
  if (masters.error)
    return <ErrorState error={masters.error} retry={() => masters.refetch()} />;
  const ready =
    masters.data["legal-entities"].length &&
    masters.data.branches.length &&
    masters.data.departments.length &&
    masters.data.designations.length &&
    masters.data["work-locations"].length &&
    masters.data["employment-types"].length;
  const labels = [
    "Personal information",
    "Employment details",
    "Contact & additional",
    "Review",
  ];
  return (
    <>
      <Link className="back-link" to="/people/employees">
        Back to employees
      </Link>
      <div className="eyebrow">EMPLOYEE REGISTRATION</div>
      <h1>Add employee</h1>
      <p className="intro">
        Create a record in this organization. Login access is managed
        separately.
      </p>
      {!ready && (
        <div className="notice">
          Organization setup is incomplete. Add legal entities, branches,
          departments, designations, work locations and employment types in{" "}
          <Link to="/organization/masters">Organization masters</Link> before
          publishing. You can save a named draft.
        </div>
      )}
      <ol className="wizard-steps">
        {labels.map((label, index) => (
          <li
            key={label}
            className={
              index === step ? "current" : index < step ? "complete" : ""
            }
          >
            <span>{index + 1}</span>
            {label}
          </li>
        ))}
      </ol>
      <form
        className="panel form-panel"
        onSubmit={(e) => {
          e.preventDefault();
          if (step < 3) setStep(step + 1);
          else save.mutate(false);
        }}
      >
        <h2>{labels[step]}</h2>
        {step === 0 && (
          <>
            <BasicFields
              value={body.basic}
              onChange={(basic) => setBody({ ...body, basic })}
            />
            {permissions.has("employee.personal.update") && (
              <>
                <h3>Private personal details</h3>
                <p className="form-hint">
                  Optional. These fields require a separate permission to view.
                </p>
                <PersonalFields
                  value={body.personal}
                  onChange={(personal) => setBody({ ...body, personal })}
                />
              </>
            )}
          </>
        )}
        {step === 1 && (
          <>
            <EmploymentFields
              masters={masters.data}
              managers={managers.data?.items ?? []}
              managerSearch={managerSearch}
              onManagerSearch={setManagerSearch}
              value={body.employment!}
              onChange={(employment) => setBody({ ...body, employment })}
            />
            <p className="form-hint">
              Employee codes are allocated when saved using tenant settings:{" "}
              {codes.data
                ? `${codes.data.prefix}${"0".repeat(codes.data.padding - 1)}1`
                : "automatic"}
              .
            </p>
            {codes.data?.manualAllowed && (
              <label className="form-field">
                <span>Manual employee code (optional)</span>
                <input
                  pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
                  value={body.manualCode ?? ""}
                  onChange={(e) =>
                    setBody({ ...body, manualCode: e.target.value || null })
                  }
                />
              </label>
            )}
          </>
        )}
        {step === 2 && (
          <>
            {permissions.has("employee.personal.update") ? (
              <ContactFields
                addresses={body.addresses}
                contacts={body.contacts}
                onAddresses={(addresses) => setBody({ ...body, addresses })}
                onContacts={(contacts) => setBody({ ...body, contacts })}
              />
            ) : (
              <p>
                Private contact information is managed by authorized HR users.
              </p>
            )}
            <div className="notice">
              Employee documents and custom fields require shared services that
              are not yet available in this checkout. This registration saves
              core employee information.
            </div>
          </>
        )}
        {step === 3 && (
          <>
            <dl className="review-grid">
              <div>
                <dt>Employee</dt>
                <dd>
                  {body.basic.displayName ||
                    `${body.basic.firstName} ${body.basic.lastName}`}
                </dd>
              </div>
              <div>
                <dt>Work email</dt>
                <dd>{body.basic.workEmail || "—"}</dd>
              </div>
              {[
                [
                  "Legal entity",
                  "legal-entities",
                  body.employment?.legalEntityId,
                ],
                ["Branch", "branches", body.employment?.branchId],
                ["Department", "departments", body.employment?.departmentId],
                ["Designation", "designations", body.employment?.designationId],
                [
                  "Employment type",
                  "employment-types",
                  body.employment?.employmentTypeId,
                ],
              ].map(([label, kind, id]) => (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>
                    {masters.data[kind as keyof typeof masters.data].find(
                      (m) => m.id === id,
                    )?.name ?? "Not selected"}
                  </dd>
                </div>
              ))}
              <div>
                <dt>Joining date</dt>
                <dd>{body.employment?.joiningDate || "Not selected"}</dd>
              </div>
              <div>
                <dt>Employment status</dt>
                <dd>{body.employment?.status}</dd>
              </div>
              <div>
                <dt>Probation</dt>
                <dd>{body.employment?.probationStatus}</dd>
              </div>
              <div>
                <dt>Personal email</dt>
                <dd>{body.personal.personalEmail || "—"}</dd>
              </div>
              <div>
                <dt>Emergency contact</dt>
                <dd>{body.contacts[0]?.name || "Not provided"}</dd>
              </div>
            </dl>
            <p className="form-hint">
              Review all steps before creating. Employee creation does not
              invite or grant login access.
            </p>
          </>
        )}
        {save.error && <ErrorState error={save.error} />}
        <div className="form-actions">
          <Link className="text-button" to="/people/employees">
            Cancel
          </Link>
          <div className="button-row">
            {step > 0 && (
              <button
                type="button"
                className="secondary"
                onClick={() => setStep(step - 1)}
              >
                Back
              </button>
            )}
            <button
              type="button"
              className="secondary"
              disabled={
                save.isPending ||
                !body.basic.firstName.trim() ||
                !body.basic.lastName.trim()
              }
              onClick={() => save.mutate(true)}
            >
              Save draft
            </button>
            <button
              className="primary"
              disabled={
                save.isPending ||
                (step === 3 &&
                  (!ready || !permissions.has("employee.employment.update")))
              }
            >
              {save.isPending
                ? "Saving…"
                : step === 3
                  ? "Create employee"
                  : "Continue"}
            </button>
          </div>
        </div>
      </form>
    </>
  );
}
