import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { Loading, ErrorState } from "../components";
import { base } from "../people/api";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";

export function SelfServicePolicies({ tenantId }: PeopleProps) {
  const policies = useQuery({
    queryKey: ["ess-policies", tenantId],
    queryFn: () =>
      api<Record<string, string>>(
        `${base(tenantId)}/configuration/ess-field-policies`,
      ),
  });
  const [changes, setChanges] = useState<Record<string, string>>({});
  const [saved, setSaved] = useState(false);
  const save = useMutation({
    mutationFn: () =>
      writeApi<Record<string, string>>(
        `${base(tenantId)}/configuration/ess-field-policies`,
        { policies: { ...policies.data, ...changes } },
        "PUT",
      ),
    onSuccess: () => {
      setChanges({});
      setSaved(true);
      policies.refetch();
    },
  });
  return (
    <>
      <div className="eyebrow">CONFIGURATION</div>
      <h1>Employee self-service</h1>
      <p className="intro">
        Choose which contact information employees may edit directly.
      </p>
      <section className="panel form-panel">
        {policies.isPending ? (
          <Loading />
        ) : policies.error ? (
          <ErrorState error={policies.error} />
        ) : (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              save.mutate();
            }}
          >
            <div className="form-grid">
              {Object.entries({
                mobileNumber: "Mobile number",
                alternateMobile: "Alternate mobile",
                personalEmail: "Personal email",
                addresses: "Addresses",
                emergencyContacts: "Emergency contacts",
              }).map(([field, label]) => (
                <Field key={field} label={label}>
                  <select
                    value={changes[field] ?? policies.data[field]}
                    onChange={(e) => {
                      setSaved(false);
                      setChanges({ ...changes, [field]: e.target.value });
                    }}
                  >
                    <option value="READ_ONLY">Read only</option>
                    <option value="DIRECT_EDIT">Direct edit</option>
                    <option value="APPROVAL_REQUIRED">
                      HR approval required — request service pending
                    </option>
                  </select>
                </Field>
              ))}
            </div>
            <div className="notice">
              Approval-required fields remain locked until the shared approval
              request service is implemented. This configuration never permits
              changes to employee codes or employment assignments.
            </div>
            {save.error && <ErrorState error={save.error} />}
            <div className="form-actions">
              <span role="status">{saved ? "Settings saved." : ""}</span>
              <button className="primary" disabled={save.isPending}>
                Save settings
              </button>
            </div>
          </form>
        )}
      </section>
    </>
  );
}
