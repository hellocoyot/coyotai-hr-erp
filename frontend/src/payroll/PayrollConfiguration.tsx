import { useState, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Route } from "../time/Approvals";

export type Rule = {
  type: string;
  method: string;
  prorate: boolean;
  expression: string | null;
  referenceCode: string | null;
  percentage: number | null;
  taxClassification: string;
};
export type Definition = {
  id: string;
  versionId: string;
  kind: string;
  code: string;
  name: string;
  legalEntityId: string | null;
  version: number;
  effectiveFrom: string;
  status: string;
  configuration: {
    component?: Rule;
    group?: {
      frequency: string;
      currency: string;
      timeZone: string;
      divisor: string;
      rounding: string;
      salaryApprovalRouteVersionId: string;
      runApprovalRouteVersionId: string;
      statutoryStatus: string;
      statutoryReason: string;
    };
    structure?: {
      items: { componentVersionId: string; amount: number }[];
      employeeCategoryId: string | null;
    };
    statutory?: {
      country: string;
      region: string;
      ruleType: string;
      sourceReference: string;
      verificationStatus: string;
    };
  };
};
export type SalaryResult = {
  lines: {
    code: string;
    name: string;
    type: string;
    amount: number;
    explanation: string;
  }[];
  gross: number;
  deductions: number;
  net: number;
  employerContributions: number;
  employerCost: number;
};
type Period = {
  id: string;
  name: string;
  groupId: string;
  fromDate: string;
  toDate: string;
  paymentDate: string;
};
type Master = { id: string; name: string };
const payroll = (tenant: string) => `${base(tenant)}/payroll`;
const value = (f: FormData, key: string) => String(f.get(key) ?? "");
const money = (amount: number) =>
  new Intl.NumberFormat(undefined, {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(amount);
function Select({
  name,
  label,
  children,
  initial = "",
  required = true,
}: {
  name: string;
  label: string;
  children: ReactNode;
  initial?: string;
  required?: boolean;
}) {
  return (
    <Field label={label}>
      <select name={name} defaultValue={initial} required={required}>
        <option value="">Choose…</option>
        {children}
      </select>
    </Field>
  );
}
function Text({
  name,
  label,
  initial = "",
  type = "text",
  required = true,
}: {
  name: string;
  label: string;
  initial?: string;
  type?: string;
  required?: boolean;
}) {
  return (
    <Field label={label}>
      <input
        name={name}
        type={type}
        defaultValue={initial}
        required={required}
        maxLength={type === "text" ? 1000 : undefined}
      />
    </Field>
  );
}
function Options({ values }: { values: string[] }) {
  return values.map((v) => (
    <option key={v} value={v}>
      {v.replaceAll("_", " ")}
    </option>
  ));
}
export function Result({ result }: { result: SalaryResult }) {
  return (
    <section className="panel">
      <h3>Calculation preview</h3>
      <div className="table-scroll">
        <table>
          <thead>
            <tr>
              <th>Component</th>
              <th>Type</th>
              <th>Amount</th>
              <th>Calculation</th>
            </tr>
          </thead>
          <tbody>
            {result.lines.map((l) => (
              <tr key={l.code}>
                <td>
                  {l.name}
                  <small>{l.code}</small>
                </td>
                <td>{l.type}</td>
                <td>{money(l.amount)}</td>
                <td>{l.explanation}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p>
        Gross {money(result.gross)} · Deductions {money(result.deductions)} ·
        Net {money(result.net)}
      </p>
      <p>
        Employer contributions {money(result.employerContributions)} · Employer
        cost {money(result.employerCost)}
      </p>
    </section>
  );
}

export function PayrollConfiguration({ tenantId, permissions }: PeopleProps) {
  const cache = useQueryClient();
  const [kind, setKind] = useState("GROUP"),
    [editing, setEditing] = useState<Definition | null | undefined>(),
    [clone, setClone] = useState(false);
  const defs = useQuery({
    queryKey: ["payroll-definitions", tenantId],
    queryFn: () => api<Definition[]>(`${payroll(tenantId)}/definitions`),
  });
  const periods = useQuery({
    queryKey: ["payroll-periods", tenantId],
    queryFn: () => api<Period[]>(`${payroll(tenantId)}/periods`),
  });
  const [periodForm, setPeriodForm] = useState(false);
  const [statusTarget, setStatusTarget] = useState<Definition>();
  const status = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${payroll(tenantId)}/definitions/${statusTarget!.id}/status`,
        {
          status: statusTarget!.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
          expectedVersion: statusTarget!.version,
          reason: value(f, "reason"),
        },
        "PATCH",
      ),
    onSuccess: () => {
      setStatusTarget(undefined);
      void cache.invalidateQueries({
        queryKey: ["payroll-definitions", tenantId],
      });
    },
  });
  const manage =
    kind === "COMPONENT"
      ? "payroll.component.manage"
      : kind === "STRUCTURE"
        ? "payroll.structure.manage"
        : kind === "STATUTORY"
          ? "payroll.statutory.manage"
          : "payroll.configuration.manage";
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">PAYROLL CONFIGURATION</div>
          <h1>Pay rules & calendars</h1>
          <p className="intro">
            Publish dated rules and preserve every version used by salary
            calculations.
          </p>
        </div>
      </div>
      <div className="button-row">
        {["GROUP", "COMPONENT", "STRUCTURE", "STATUTORY"].map((k) => (
          <button
            key={k}
            className={kind === k ? "primary" : "secondary"}
            onClick={() => {
              setKind(k);
              setEditing(undefined);
            }}
          >
            {k === "STATUTORY"
              ? "Statutory sources"
              : k === "GROUP"
                ? "Payroll groups"
                : k === "COMPONENT"
                  ? "Salary components"
                  : "Salary structures"}
          </button>
        ))}
      </div>
      {defs.isPending ? (
        <Loading />
      ) : defs.error ? (
        <ErrorState error={defs.error} />
      ) : (
        <>
          {permissions.has(manage) && (
            <p>
              <button
                className="primary"
                onClick={() => {
                  setClone(false);
                  setEditing(null);
                }}
              >
                Create {kind.toLowerCase()}
              </button>
            </p>
          )}
          {editing !== undefined && (
            <DefinitionForm
              key={`${kind}-${editing?.versionId ?? "new"}-${clone}`}
              tenantId={tenantId}
              kind={kind}
              prior={editing}
              clone={clone}
              definitions={defs.data}
              done={() => {
                setEditing(undefined);
                void cache.invalidateQueries({
                  queryKey: ["payroll-definitions", tenantId],
                });
              }}
            />
          )}
          <section className="panel">
            <h2>
              {kind === "STATUTORY"
                ? "Statutory source register"
                : "Published versions"}
            </h2>
            {kind === "STATUTORY" && (
              <p>
                Sources remain unverified. This register does not enable PF,
                ESI, professional tax or TDS calculations.
              </p>
            )}
            {!defs.data.some((d) => d.kind === kind) ? (
              <EmptyState title="No published definitions">
                Create the rules for this organization.
              </EmptyState>
            ) : (
              <div className="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th>Definition</th>
                      <th>Effective</th>
                      <th>Version</th>
                      <th>Status</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {defs.data
                      .filter((d) => d.kind === kind)
                      .map((d) => (
                        <tr key={d.versionId}>
                          <td>
                            {d.name}
                            <small>{d.code}</small>
                          </td>
                          <td>{formatDate(d.effectiveFrom)}</td>
                          <td>{d.version}</td>
                          <td>
                            <Status value={d.status} />
                          </td>
                          <td>
                            {permissions.has(manage) && (
                              <>
                                <button
                                  className="text-button"
                                  onClick={() => {
                                    setClone(false);
                                    setEditing(d);
                                  }}
                                >
                                  Publish revision
                                </button>
                                {kind === "STRUCTURE" && (
                                  <button
                                    className="text-button"
                                    onClick={() => {
                                      setClone(true);
                                      setEditing(d);
                                    }}
                                  >
                                    Clone structure
                                  </button>
                                )}
                                <button
                                  className="text-button"
                                  onClick={() => setStatusTarget(d)}
                                >
                                  {d.status === "ACTIVE"
                                    ? "Deactivate"
                                    : "Activate"}
                                </button>
                              </>
                            )}
                          </td>
                        </tr>
                      ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
          {statusTarget && (
            <form
              className="panel"
              onSubmit={(e) => {
                e.preventDefault();
                status.mutate(new FormData(e.currentTarget));
              }}
            >
              <h3>Change {statusTarget.name} status</h3>
              <Text name="reason" label="Reason *" />
              {status.error && <ErrorState error={status.error} />}
              <button className="primary" disabled={status.isPending}>
                Save status
              </button>
              <button
                type="button"
                className="secondary"
                onClick={() => setStatusTarget(undefined)}
              >
                Cancel
              </button>
            </form>
          )}
          {kind === "GROUP" && (
            <section className="panel">
              <div className="panel-heading">
                <h2>Monthly pay periods</h2>
                {permissions.has("payroll.configuration.manage") && (
                  <button
                    className="primary"
                    onClick={() => setPeriodForm(!periodForm)}
                  >
                    Create period
                  </button>
                )}
              </div>
              {periodForm && (
                <PeriodForm
                  tenantId={tenantId}
                  definitions={defs.data}
                  done={() => {
                    setPeriodForm(false);
                    void periods.refetch();
                  }}
                />
              )}
              {periods.error && <ErrorState error={periods.error} />}
              <div className="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th>Period</th>
                      <th>From</th>
                      <th>Through</th>
                      <th>Payment date</th>
                    </tr>
                  </thead>
                  <tbody>
                    {periods.data?.map((p) => (
                      <tr key={p.id}>
                        <td>{p.name}</td>
                        <td>{formatDate(p.fromDate)}</td>
                        <td>{formatDate(p.toDate)}</td>
                        <td>{formatDate(p.paymentDate)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          )}
          {kind === "STRUCTURE" && permissions.has("payroll.salary.view") && (
            <PreviewForm tenantId={tenantId} definitions={defs.data} />
          )}
        </>
      )}
    </>
  );
}

function DefinitionForm({
  tenantId,
  kind,
  prior,
  clone,
  definitions,
  done,
}: {
  tenantId: string;
  kind: string;
  prior: Definition | null;
  clone: boolean;
  definitions: Definition[];
  done: () => void;
}) {
  const [method, setMethod] = useState(
    prior?.configuration.component?.method ?? "FIXED",
  );
  const [items, setItems] = useState(
    prior?.configuration.structure?.items.map((i) => ({
      ...i,
      amount: String(i.amount),
    })) ?? [{ componentVersionId: "", amount: "0" }],
  );
  const masters = useQuery({
    queryKey: ["payroll-entities", tenantId],
    queryFn: () =>
      api<Master[]>(
        `${base(tenantId)}/organization/masters/legal-entities?activeOnly=true`,
      ),
    enabled: kind !== "COMPONENT",
  });
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
    enabled: kind === "GROUP",
  });
  const rule = prior?.configuration.component,
    group = prior?.configuration.group,
    statutory = prior?.configuration.statutory;
  const save = useMutation({
    mutationFn: (f: FormData) => {
      let configuration: object = {};
      if (kind === "GROUP")
        configuration = {
          group: {
            frequency: "MONTHLY",
            currency: value(f, "currency"),
            timeZone: value(f, "timeZone"),
            divisor: value(f, "divisor"),
            rounding: value(f, "rounding"),
            salaryApprovalRouteVersionId: value(f, "salaryRoute"),
            runApprovalRouteVersionId: value(f, "runRoute"),
            statutoryStatus: value(f, "statutoryStatus"),
            statutoryReason: value(f, "statutoryReason"),
          },
        };
      if (kind === "COMPONENT")
        configuration = {
          component: {
            type: value(f, "type"),
            method,
            prorate: method === "FIXED" && f.has("prorate"),
            expression: method === "FORMULA" ? value(f, "expression") : null,
            referenceCode:
              method === "PERCENTAGE" ? value(f, "referenceCode") : null,
            percentage: method === "PERCENTAGE" ? value(f, "percentage") : null,
            taxClassification: value(f, "taxClassification"),
          },
        };
      if (kind === "STRUCTURE")
        configuration = { structure: { items, employeeCategoryId: null } };
      if (kind === "STATUTORY")
        configuration = {
          statutory: {
            country: value(f, "country"),
            region: value(f, "region"),
            ruleType: value(f, "ruleType"),
            sourceReference: value(f, "sourceReference"),
            verificationStatus: "UNVERIFIED",
          },
        };
      return writeApi(
        `${payroll(tenantId)}/definitions${prior && !clone ? `/${prior.id}/versions` : ""}`,
        {
          kind,
          code: value(f, "code"),
          name: value(f, "name"),
          legalEntityId: kind === "COMPONENT" ? null : value(f, "entity"),
          effectiveFrom: value(f, "effective"),
          expectedVersion: prior && !clone ? prior.version : 0,
          configuration,
        },
      );
    },
    onSuccess: done,
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>
        {clone
          ? "Clone structure"
          : prior
            ? "Publish revised definition"
            : "New definition"}
      </h2>
      <div className="form-grid">
        <Field label="Code *">
          <input
            name="code"
            required
            pattern="[A-Z][A-Z0-9_]{1,39}"
            maxLength={40}
            defaultValue={clone ? "" : prior?.code}
            readOnly={!!prior && !clone}
          />
        </Field>
        <Text name="name" label="Name *" initial={prior?.name} />
        <Text
          name="effective"
          label="Effective from *"
          type="date"
          initial={prior && !clone ? "" : prior?.effectiveFrom}
        />
        {kind !== "COMPONENT" && (
          <Select
            name="entity"
            label="Legal entity *"
            initial={prior?.legalEntityId ?? ""}
          >
            {masters.data?.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </Select>
        )}
        {kind === "GROUP" && (
          <>
            <Text
              name="currency"
              label="Currency code *"
              initial={group?.currency ?? "INR"}
            />
            <Text
              name="timeZone"
              label="Time zone *"
              initial={group?.timeZone ?? "Asia/Kolkata"}
            />
            <Select
              name="divisor"
              label="Proration divisor *"
              initial={group?.divisor ?? "CALENDAR_DAYS"}
            >
              <Options values={["CALENDAR_DAYS"]} />
            </Select>
            <Select
              name="rounding"
              label="Rounding *"
              initial={group?.rounding ?? "HALF_UP"}
            >
              <Options values={["HALF_UP", "HALF_EVEN", "DOWN"]} />
            </Select>
            <Select
              name="salaryRoute"
              label="Salary approval route *"
              initial={group?.salaryApprovalRouteVersionId}
            >
              {routes.data
                ?.filter((r) => r.domain === "PAYROLL_SALARY")
                .map((r) => (
                  <option key={r.versionId} value={r.versionId}>
                    {r.name} v{r.version}
                  </option>
                ))}
            </Select>
            <Select
              name="runRoute"
              label="Payroll run approval route *"
              initial={group?.runApprovalRouteVersionId}
            >
              {routes.data
                ?.filter((r) => r.domain === "PAYROLL_RUN")
                .map((r) => (
                  <option key={r.versionId} value={r.versionId}>
                    {r.name} v{r.version}
                  </option>
                ))}
            </Select>
            <Select
              name="statutoryStatus"
              label="Statutory assessment *"
              initial={group?.statutoryStatus ?? "UNVERIFIED"}
            >
              <Options values={["UNVERIFIED", "NOT_APPLICABLE"]} />
            </Select>
            <Text
              name="statutoryReason"
              label="Statutory assessment reason *"
              initial={group?.statutoryReason}
            />
          </>
        )}
        {kind === "COMPONENT" && (
          <>
            <Select
              name="type"
              label="Component type *"
              initial={rule?.type ?? "EARNING"}
            >
              <Options
                values={["EARNING", "DEDUCTION", "EMPLOYER", "INFORMATION"]}
              />
            </Select>
            <Field label="Calculation method *">
              <select
                value={method}
                onChange={(e) => setMethod(e.target.value)}
              >
                <Options
                  values={["FIXED", "PERCENTAGE", "FORMULA", "MANUAL"]}
                />
              </select>
            </Field>
            {method === "FIXED" && (
              <label>
                <input
                  type="checkbox"
                  name="prorate"
                  defaultChecked={rule?.prorate ?? true}
                />{" "}
                Prorate by payable factor
              </label>
            )}
            {method === "PERCENTAGE" && (
              <>
                <Text
                  name="referenceCode"
                  label="Base component code *"
                  initial={rule?.referenceCode ?? ""}
                />
                <Text
                  name="percentage"
                  label="Percentage *"
                  initial={String(rule?.percentage ?? "")}
                />
              </>
            )}
            {method === "FORMULA" && (
              <Text
                name="expression"
                label="Arithmetic expression *"
                initial={rule?.expression ?? ""}
              />
            )}
            <Text
              name="taxClassification"
              label="Tax classification label *"
              initial={rule?.taxClassification ?? "UNASSESSED"}
            />
          </>
        )}
        {kind === "STATUTORY" && (
          <>
            <Text
              name="country"
              label="Country code *"
              initial={statutory?.country ?? "IN"}
            />
            <Text
              name="region"
              label="State / region *"
              initial={statutory?.region}
            />
            <Text
              name="ruleType"
              label="Statutory category *"
              initial={statutory?.ruleType}
            />
            <Text
              name="sourceReference"
              label="Official source URL *"
              type="url"
              initial={statutory?.sourceReference}
            />
          </>
        )}
      </div>
      {kind === "STRUCTURE" && (
        <>
          <h3>Structure components</h3>
          {items.map((item, index) => (
            <div className="form-grid" key={index}>
              <Field label={`Component ${index + 1} *`}>
                <select
                  required
                  value={item.componentVersionId}
                  onChange={(e) =>
                    setItems(
                      items.map((v, i) =>
                        i === index
                          ? { ...v, componentVersionId: e.target.value }
                          : v,
                      ),
                    )
                  }
                >
                  <option value="">Choose component</option>
                  {definitions
                    .filter(
                      (d) => d.kind === "COMPONENT" && d.status === "ACTIVE",
                    )
                    .map((d) => (
                      <option key={d.versionId} value={d.versionId}>
                        {d.code} · {d.name} v{d.version} ·{" "}
                        {d.configuration.component?.method}
                      </option>
                    ))}
                </select>
              </Field>
              <Field label={`Fixed amount ${index + 1} *`}>
                <input
                  required
                  type="number"
                  min="0"
                  step="0.0001"
                  value={item.amount}
                  onChange={(e) =>
                    setItems(
                      items.map((v, i) =>
                        i === index ? { ...v, amount: e.target.value } : v,
                      ),
                    )
                  }
                />
              </Field>
              <button
                className="text-button"
                type="button"
                disabled={items.length === 1}
                onClick={() => setItems(items.filter((_, i) => i !== index))}
              >
                Remove component
              </button>
            </div>
          ))}
          <button
            type="button"
            className="secondary"
            disabled={items.length >= 60}
            onClick={() =>
              setItems([...items, { componentVersionId: "", amount: "0" }])
            }
          >
            Add component
          </button>
          <p className="form-hint">
            Derived and manual components use zero fixed amount. Formula
            references must exist in this structure.
          </p>
        </>
      )}
      {kind === "GROUP" && (
        <p className="form-hint">
          Monthly calendar periods are supported. An unverified statutory
          assessment blocks payroll finalization.
        </p>
      )}
      {masters.error && <ErrorState error={masters.error} />}
      {routes.error && <ErrorState error={routes.error} />}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish version
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
function PeriodForm({
  tenantId,
  definitions,
  done,
}: {
  tenantId: string;
  definitions: Definition[];
  done: () => void;
}) {
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${payroll(tenantId)}/periods`, {
        groupVersionId: value(f, "group"),
        name: value(f, "name"),
        fromDate: value(f, "from"),
        toDate: value(f, "to"),
        cutoffDate: value(f, "cutoff"),
        processingDate: value(f, "processing"),
        paymentDate: value(f, "payment"),
      }),
    onSuccess: done,
  });
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <div className="form-grid">
        <Select name="group" label="Payroll group *">
          {definitions
            .filter((d) => d.kind === "GROUP" && d.status === "ACTIVE")
            .map((d) => (
              <option key={d.versionId} value={d.versionId}>
                {d.name} v{d.version}
              </option>
            ))}
        </Select>
        <Text name="name" label="Period name *" />
        {[
          ["from", "From date *"],
          ["to", "Through date *"],
          ["cutoff", "Attendance cutoff *"],
          ["processing", "Processing date *"],
          ["payment", "Expected payment date *"],
        ].map(([name, label]) => (
          <Text key={name} name={name} label={label} type="date" />
        ))}
      </div>
      {save.error && <ErrorState error={save.error} />}
      <button className="primary" disabled={save.isPending}>
        Save period
      </button>
    </form>
  );
}
function PreviewForm({
  tenantId,
  definitions,
}: {
  tenantId: string;
  definitions: Definition[];
}) {
  const preview = useMutation({
    mutationFn: (f: FormData) =>
      writeApi<SalaryResult>(`${payroll(tenantId)}/salary-preview`, {
        structureVersionId: value(f, "structure"),
        componentValues: {},
        payableFactor: value(f, "factor"),
        rounding: value(f, "rounding"),
      }),
  });
  return (
    <>
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault();
          preview.mutate(new FormData(e.currentTarget));
        }}
      >
        <h3>Preview a published structure</h3>
        <div className="form-grid">
          <Select name="structure" label="Salary structure *">
            {definitions
              .filter((d) => d.kind === "STRUCTURE")
              .map((d) => (
                <option key={d.versionId} value={d.versionId}>
                  {d.name} v{d.version}
                </option>
              ))}
          </Select>
          <Field label="Payable factor *">
            <input
              name="factor"
              required
              type="number"
              min="0"
              max="1"
              step="0.000000000001"
              defaultValue="1"
            />
          </Field>
          <Select name="rounding" label="Preview rounding *" initial="HALF_UP">
            <Options values={["HALF_UP", "HALF_EVEN", "DOWN"]} />
          </Select>
        </div>
        {preview.error && <ErrorState error={preview.error} />}
        <button className="primary" disabled={preview.isPending}>
          Preview calculation
        </button>
      </form>
      {preview.data && <Result result={preview.data} />}
    </>
  );
}

type Assignment = {
  id: string;
  employeeId: string;
  employeeName: string;
  groupId: string;
  structureVersionId: string;
  fromDate: string;
  toDate: string;
  componentValues: Record<string, number>;
  reason: string;
  status: string;
};
export function EmployeeSalaries({ tenantId, permissions }: PeopleProps) {
  const [form, setForm] = useState(false),
    [structureId, setStructureId] = useState("");
  const [requestKey, setRequestKey] = useState(() => crypto.randomUUID());
  const salaries = useQuery({
    queryKey: ["payroll-salaries", tenantId],
    queryFn: () => api<Assignment[]>(`${payroll(tenantId)}/salaries`),
  });
  const defs = useQuery({
    queryKey: ["payroll-definitions", tenantId],
    queryFn: () => api<Definition[]>(`${payroll(tenantId)}/definitions`),
    enabled: form,
  });
  const employees = useQuery({
    queryKey: ["payroll-employees", tenantId],
    queryFn: () =>
      api<{
        items: { id: string; displayName: string; employeeCode: string }[];
      }>(`${base(tenantId)}/employees?size=100`),
    enabled: form,
  });
  const selected = defs.data?.find((d) => d.versionId === structureId);
  const fixed =
    selected?.configuration.structure?.items
      .map((i) => ({
        item: i,
        definition: defs.data?.find(
          (d) => d.versionId === i.componentVersionId,
        ),
      }))
      .filter(
        (v) => v.definition?.configuration.component?.method === "FIXED",
      ) ?? [];
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${payroll(tenantId)}/salaries`, {
        requestKey,
        employeeId: value(f, "employee"),
        groupVersionId: value(f, "group"),
        structureVersionId: structureId,
        fromDate: value(f, "from"),
        toDate: value(f, "to"),
        componentValues: Object.fromEntries(
          fixed.map((v) => [
            v.definition!.code,
            value(f, `amount-${v.definition!.code}`),
          ]),
        ),
        reason: value(f, "reason"),
      }),
    onSuccess: () => {
      setForm(false);
      setRequestKey(crypto.randomUUID());
      void salaries.refetch();
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">EMPLOYEE COMPENSATION</div>
          <h1>Employee salaries</h1>
          <p className="intro">
            Dated assignments require independent approval. Split assignments at
            organization transfers.
          </p>
        </div>
        {permissions.has("payroll.salary.assign") && (
          <button className="primary" onClick={() => setForm(!form)}>
            Assign salary
          </button>
        )}
      </div>
      {form && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            save.mutate(new FormData(e.currentTarget));
          }}
        >
          <h2>New salary assignment</h2>
          <div className="form-grid">
            <Select name="employee" label="Employee *">
              {employees.data?.items.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.displayName} · {e.employeeCode}
                </option>
              ))}
            </Select>
            <Select name="group" label="Payroll group *">
              {defs.data
                ?.filter((d) => d.kind === "GROUP" && d.status === "ACTIVE")
                .map((d) => (
                  <option key={d.versionId} value={d.versionId}>
                    {d.name} v{d.version}
                  </option>
                ))}
            </Select>
            <Field label="Salary structure *">
              <select
                required
                value={structureId}
                onChange={(e) => setStructureId(e.target.value)}
              >
                <option value="">Choose structure</option>
                {defs.data
                  ?.filter(
                    (d) => d.kind === "STRUCTURE" && d.status === "ACTIVE",
                  )
                  .map((d) => (
                    <option key={d.versionId} value={d.versionId}>
                      {d.name} v{d.version}
                    </option>
                  ))}
              </select>
            </Field>
            <Text name="from" label="Effective from *" type="date" />
            <Text name="to" label="Effective through *" type="date" />
            <Text name="reason" label="Assignment reason *" />
            {fixed.map((v) => (
              <Field
                key={`${structureId}-${v.definition!.code}`}
                label={`${v.definition!.name} amount *`}
              >
                <input
                  required
                  name={`amount-${v.definition!.code}`}
                  type="number"
                  min="0"
                  step="0.0001"
                  defaultValue={v.item.amount}
                />
              </Field>
            ))}
          </div>
          <p className="form-hint">
            Monthly fixed salary is supported. Employee selection currently
            shows up to 100 records; broader directory search is pending.
          </p>
          {employees.error && <ErrorState error={employees.error} />}
          {defs.error && <ErrorState error={defs.error} />}
          {save.error && <ErrorState error={save.error} />}
          <div className="button-row">
            <button className="primary" disabled={save.isPending}>
              Submit salary for approval
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setForm(false)}
            >
              Cancel
            </button>
          </div>
        </form>
      )}
      {salaries.isPending ? (
        <Loading />
      ) : salaries.error ? (
        <ErrorState error={salaries.error} />
      ) : !salaries.data.length ? (
        <EmptyState title="No salary assignments">
          Approved salaries will retain their original structure and component
          versions.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>Effective dates</th>
                  <th>Fixed values</th>
                  <th>Status</th>
                  <th>Reason</th>
                </tr>
              </thead>
              <tbody>
                {salaries.data.map((s) => (
                  <tr key={s.id}>
                    <td>{s.employeeName}</td>
                    <td>
                      {formatDate(s.fromDate)} — {formatDate(s.toDate)}
                    </td>
                    <td>
                      {Object.entries(s.componentValues).map(
                        ([code, amount]) => (
                          <div key={code}>
                            {code} {money(amount)}
                          </div>
                        ),
                      )}
                    </td>
                    <td>
                      <Status value={s.status} />
                    </td>
                    <td>{s.reason}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  );
}
