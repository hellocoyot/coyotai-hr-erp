import { useEffect, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router-dom";
import { api, pdfApi, writeApi } from "../api";
import { ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, useMasters } from "../people/api";
import type { PeopleProps, Employee } from "../people/types";
import type {
  Definition as PayDefinition,
  SalaryResult,
} from "../payroll/PayrollConfiguration";
import type { LetterTemplate } from "../operations/LetterTemplates";
import type { Job, Selection, Page } from "./types";
import { Pager, Select, Text, val, endpoint } from "./shared";

type Terms = {
  workLocationId: string;
  employeeCategoryId: string | null;
  reportingManagerId: string | null;
  probationStatus: string;
  probationEndDate: string | null;
  workingArrangement: string;
};
type Compensation = {
  groupVersionId: string;
  structureVersionId: string;
  monthlyAmount: number;
  currency: string;
  basis: string;
  componentValues: Record<string, number>;
  remarks: string;
  additionalTerms: string;
};
export type Offer = {
  id: string;
  versionId: string;
  code: string;
  version: number;
  rowVersion: number;
  selectionId: string;
  applicationId: string;
  candidateId: string;
  candidateName: string;
  jobId: string;
  jobTitle: string;
  legalEntityId: string;
  branchId: string;
  status: string;
  approvalStatus: string;
  joiningDate: string;
  issueDate: string;
  expiryDate: string;
  templateVersionId: string;
  routeVersionId: string;
  terms: Terms;
  privateTerms: {
    compensation: Compensation;
    calculation: SalaryResult;
  } | null;
  documentId: string | null;
  deliveryStatus: string;
  releasedAt: string | null;
  responseAt: string | null;
  workflowId: string | null;
  capacityResolved: boolean;
};
type Options = {
  selection: Selection;
  job: Job;
  templates: LetterTemplate[];
  payrollDefinitions: PayDefinition[];
  routes: { version_id: string; name: string; version: number }[];
};
const offerBase = (tenant: string) => `${base(tenant)}/job-offers`;
const states = [
  "DRAFT",
  "PENDING_APPROVAL",
  "APPROVED",
  "REJECTED",
  "RELEASED",
  "ACCEPTED",
  "DECLINED",
  "EXPIRED",
  "WITHDRAWN",
  "SUPERSEDED",
];
const localDate = () => new Date().toLocaleDateString("en-CA");
function Preview({ blob, close }: { blob: Blob | null; close: () => void }) {
  const [url, setUrl] = useState("");
  useEffect(() => {
    if (!blob) {
      setUrl("");
      return;
    }
    const next = URL.createObjectURL(blob);
    setUrl(next);
    return () => URL.revokeObjectURL(next);
  }, [blob]);
  if (!url) return null;
  return (
    <section className="panel">
      <div className="panel-heading">
        <h3>Private offer preview</h3>
        <button type="button" className="text-button" onClick={close}>
          Close PDF preview
        </button>
      </div>
      <a href={url} download="offer-preview.pdf">
        Download preview PDF
      </a>
      <iframe
        title="Private offer letter PDF"
        src={url}
        style={{ width: "100%", height: 650, border: 0 }}
      />
    </section>
  );
}

export function Offers({ tenantId, permissions }: PeopleProps) {
  const [params, setParams] = useSearchParams(),
    [editing, setEditing] = useState<{ prior?: Offer; revision?: boolean }>();
  const page = Math.max(0, Number(params.get("page") ?? 0) || 0),
    id = params.get("offerId"),
    cache = useQueryClient();
  const set = (key: string, value: string) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      if (value) next.set(key, value);
      else next.delete(key);
      if (key !== "page" && key !== "offerId") next.delete("page");
      return next;
    });
  const filter = new URLSearchParams(params);
  filter.delete("offerId");
  filter.set("page", String(page));
  const list = useQuery({
    queryKey: ["job-offers", tenantId, filter.toString()],
    staleTime: 0,
    queryFn: () => api<Page<Offer>>(`${offerBase(tenantId)}?${filter}`),
  });
  const detail = useQuery({
    queryKey: ["job-offer", tenantId, id],
    staleTime: 0,
    enabled: !!id,
    queryFn: () => api<Offer>(`${offerBase(tenantId)}/${id}`),
  });
  const masters = useMasters(tenantId, permissions.has("organization.view"));
  const jobs = useQuery({
    queryKey: ["recruitment-offer-job-options", tenantId],
    enabled: permissions.has("recruitment.job.view"),
    queryFn: () =>
      api<Page<Job>>(`${endpoint(tenantId)}/job-openings?size=100`),
  });
  const refresh = () => {
    void cache.invalidateQueries({
      predicate: (q) =>
        q.queryKey[1] === tenantId &&
        /^(job-|recruitment-|candidate-|selection-)/.test(
          String(q.queryKey[0]),
        ),
    });
  };
  const mayCreate =
    permissions.has("recruitment.offer.create") &&
    permissions.has("recruitment.compensation.manage") &&
    permissions.has("recruitment.compensation.view");
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">RECRUITMENT · OFFERS</div>
          <h1>Job offers</h1>
          <p className="intro">
            Approve and issue versioned terms against an existing selection
            reservation. Acceptance, delivery and joining remain separate
            events.
          </p>
        </div>
        {mayCreate && (
          <button className="primary" onClick={() => setEditing({})}>
            Create offer
          </button>
        )}
      </div>
      <section className="panel">
        <div className="form-grid">
          <Field label="Candidate or offer search">
            <input
              value={params.get("search") ?? ""}
              onChange={(e) => set("search", e.target.value)}
            />
          </Field>
          <Field label="Offer status filter">
            <select
              value={params.get("status") ?? ""}
              onChange={(e) => set("status", e.target.value)}
            >
              <option value="">All offer states</option>
              {states.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </Field>
          <Field label="Approval status filter">
            <select
              value={params.get("approvalStatus") ?? ""}
              onChange={(e) => set("approvalStatus", e.target.value)}
            >
              <option value="">All approval states</option>
              {["NOT_SUBMITTED", "PENDING", "APPROVED", "REJECTED"].map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </Field>
          <Field label="Vacancy filter">
            <select
              value={params.get("jobId") ?? ""}
              onChange={(e) => set("jobId", e.target.value)}
            >
              <option value="">All visible vacancies</option>
              {jobs.data?.items.map((j) => (
                <option key={j.id} value={j.id}>
                  {j.code} · {j.title}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Legal entity filter">
            <select
              value={params.get("legalEntityId") ?? ""}
              onChange={(e) => set("legalEntityId", e.target.value)}
            >
              <option value="">All visible entities</option>
              {masters.data?.["legal-entities"].map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Branch filter">
            <select
              value={params.get("branchId") ?? ""}
              onChange={(e) => set("branchId", e.target.value)}
            >
              <option value="">All visible branches</option>
              {masters.data?.branches.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Issue date from">
            <input
              type="date"
              value={params.get("fromDate") ?? ""}
              onChange={(e) => set("fromDate", e.target.value)}
            />
          </Field>
          <Field label="Issue date to">
            <input
              type="date"
              value={params.get("toDate") ?? ""}
              onChange={(e) => set("toDate", e.target.value)}
            />
          </Field>
        </div>
      </section>
      {editing && (
        <OfferWizard
          key={`${editing.prior?.versionId ?? "new"}-${editing.revision ?? false}`}
          tenantId={tenantId}
          permissions={permissions}
          prior={editing.prior}
          revision={!!editing.revision}
          done={(offer) => {
            setEditing(undefined);
            if (offer) {
              set("offerId", offer.id);
              refresh();
            }
          }}
        />
      )}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Offer / candidate</th>
                  <th>Vacancy / entity</th>
                  <th>Joining</th>
                  <th>Offer / approval</th>
                  <th>Delivery</th>
                  <th>Released / response</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((o) => (
                  <tr key={o.id}>
                    <td>
                      {o.code} · v{o.version}
                      <small>{o.candidateName}</small>
                    </td>
                    <td>
                      {o.jobTitle}
                      <small>
                        {masters.data?.["legal-entities"].find(
                          (e) => e.id === o.legalEntityId,
                        )?.name ?? o.legalEntityId}
                      </small>
                    </td>
                    <td>{o.joiningDate}</td>
                    <td>
                      <Status value={o.status} />
                      <small>{o.approvalStatus}</small>
                    </td>
                    <td>
                      <Status value={o.deliveryStatus} />
                    </td>
                    <td>
                      {o.releasedAt
                        ? new Date(o.releasedAt).toLocaleDateString()
                        : "Not released"}
                      <small>
                        {o.responseAt
                          ? new Date(o.responseAt).toLocaleDateString()
                          : "No response recorded"}
                      </small>
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => set("offerId", o.id)}
                      >
                        Offer details & history
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {list.data.items.length === 0 && (
            <p>No offers match your authorized filters.</p>
          )}
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={(p) => set("page", String(p))}
          />
        </section>
      )}
      {id &&
        (detail.isPending ? (
          <Loading />
        ) : detail.error ? (
          <ErrorState error={detail.error} />
        ) : (
          <OfferDetail
            key={id}
            tenantId={tenantId}
            permissions={permissions}
            offer={detail.data}
            close={() => set("offerId", "")}
            refresh={refresh}
            edit={(revision) => setEditing({ prior: detail.data, revision })}
          />
        ))}
    </>
  );
}

function OfferDetail({
  tenantId,
  permissions,
  offer,
  close,
  refresh,
  edit,
}: PeopleProps & {
  offer: Offer;
  close: () => void;
  refresh: () => void;
  edit: (revision: boolean) => void;
}) {
  const [blob, setBlob] = useState<Blob | null>(null),
    [shown, setShown] = useState<string>(),
    [releaseKey, setReleaseKey] = useState(() => crypto.randomUUID()),
    [responseKey, setResponseKey] = useState(() => crypto.randomUUID());
  const versions = useQuery({
    queryKey: ["job-offer-versions", tenantId, offer.id, offer.rowVersion],
    staleTime: 0,
    queryFn: () => api<Offer[]>(`${offerBase(tenantId)}/${offer.id}/versions`),
  });
  const history = useQuery({
    queryKey: ["job-offer-history", tenantId, offer.id, offer.rowVersion],
    staleTime: 0,
    queryFn: () =>
      api<
        {
          action: string;
          previous_status: string;
          next_status: string;
          reason: string;
          created_at: string;
          version: number;
        }[]
      >(`${offerBase(tenantId)}/${offer.id}/history`),
  });
  const evidence = useQuery({
    queryKey: ["job-offer-evidence", tenantId, offer.id, offer.rowVersion],
    enabled: permissions.has("recruitment.compensation.view"),
    queryFn: () =>
      api<{
        releases: {
          version: number;
          channel: string;
          evidence: string;
          actor_id: string;
          created_at: string;
        }[];
        responses: {
          version: number;
          response: string;
          response_date: string;
          source: string;
          evidence: string;
          remarks: string;
          actor_id: string;
          created_at: string;
        }[];
      }>(`${offerBase(tenantId)}/${offer.id}/evidence`),
  });
  useEffect(() => setShown(undefined), [offer.versionId]);
  const current = shown
      ? (versions.data?.find((v) => v.versionId === shown) ?? offer)
      : offer,
    latest = current.versionId === offer.versionId;
  const approvals = useQuery({
    queryKey: [
      "job-offer-approval-history",
      tenantId,
      current.workflowId,
      current.rowVersion,
    ],
    enabled: !!current.workflowId && permissions.has("workflow.view"),
    queryFn: () =>
      api<
        { action: string; step: number; comments: string; created_at: string }[]
      >(`${base(tenantId)}/workflows/${current.workflowId}/history`),
  });
  const preview = useMutation({
    mutationFn: () => pdfApi(`${offerBase(tenantId)}/${offer.id}/preview`, {}),
    onSuccess: setBlob,
  });
  const command = useMutation({
    mutationFn: ({ action, body }: { action: string; body: unknown }) =>
      writeApi<Offer>(`${offerBase(tenantId)}/${offer.id}/${action}`, body),
    onSuccess: () => {
      setBlob(null);
      setReleaseKey(crypto.randomUUID());
      setResponseKey(crypto.randomUUID());
      refresh();
      void versions.refetch();
      void history.refetch();
    },
  });
  const terminal = ["DECLINED", "EXPIRED", "WITHDRAWN", "SUPERSEDED"].includes(
    current.status,
  );
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>
          {current.code} · v{current.version} · {current.candidateName}
        </h2>
        <button className="text-button" onClick={close}>
          Close offer
        </button>
      </div>
      <p>
        {current.jobTitle} · <Status value={current.status} /> · Approval:{" "}
        {current.approvalStatus}
      </p>
      <p>
        Joining {current.joiningDate} · Issued {current.issueDate} · Valid until{" "}
        {current.expiryDate}
      </p>
      <p>
        Delivery: <Status value={current.deliveryStatus} /> ·{" "}
        {current.capacityResolved
          ? "Capacity resolved"
          : "Existing selection reservation retained"}
      </p>
      <p>
        {current.terms.workingArrangement} · Probation{" "}
        {current.terms.probationStatus}
        {current.terms.probationEndDate &&
          ` until ${current.terms.probationEndDate}`}
      </p>
      {current.privateTerms ? (
        <>
          <h3>Authorized compensation</h3>
          <p>
            {current.privateTerms.compensation.monthlyAmount.toFixed(2)}{" "}
            {current.privateTerms.compensation.currency} gross/month
          </p>
          <SalaryBreakdown calculation={current.privateTerms.calculation} />
          <p>{current.privateTerms.compensation.remarks}</p>
          <p>{current.privateTerms.compensation.additionalTerms}</p>
        </>
      ) : (
        <p>
          Compensation and offer documents require separate financial
          permission.
        </p>
      )}
      <div className="button-row">
        {latest && current.privateTerms && (
          <button
            className="secondary"
            disabled={preview.isPending}
            onClick={() => preview.mutate()}
          >
            Preview current offer PDF
          </button>
        )}
        {current.documentId && current.privateTerms && (
          <a
            className="button secondary"
            href={`${offerBase(tenantId)}/${current.id}/versions/${current.versionId}/document`}
          >
            Download issued offer v{current.version}
          </a>
        )}
        {latest &&
          permissions.has("recruitment.offer.update") &&
          current.privateTerms &&
          !current.capacityResolved &&
          (current.status === "DRAFT" ? (
            <button className="secondary" onClick={() => edit(false)}>
              Edit offer draft
            </button>
          ) : (
            !terminal && (
              <button className="secondary" onClick={() => edit(true)}>
                Prepare revised offer
              </button>
            )
          ))}
        {current.workflowId && permissions.has("workflow.view") && (
          <Link to="/approvals">View shared approval inbox</Link>
        )}
      </div>
      <p>
        A PDF is not proof of delivery or acceptance. Replacing an issued offer
        requires release authority and independent reapproval. Accepting an
        offer does not confirm joining or create an employee.
      </p>
      {latest && current.privateTerms && (
        <>
          {current.status === "DRAFT" &&
            permissions.has("recruitment.offer.submit") && (
              <form
                className="panel"
                key={`submit-${current.rowVersion}`}
                onSubmit={(e) => {
                  e.preventDefault();
                  command.mutate({
                    action: "submit",
                    body: {
                      version: current.rowVersion,
                      reason: val(new FormData(e.currentTarget), "reason"),
                    },
                  });
                }}
              >
                <Text name="reason" label="Offer submission reason *" />
                <button className="primary" disabled={command.isPending}>
                  Submit offer for independent approval
                </button>
              </form>
            )}
          {current.status === "APPROVED" &&
            permissions.has("recruitment.offer.release") && (
              <form
                className="panel"
                key={`release-${current.rowVersion}`}
                onSubmit={(e) => {
                  e.preventDefault();
                  const f = new FormData(e.currentTarget);
                  command.mutate({
                    action: "release",
                    body: {
                      requestKey: releaseKey,
                      version: current.rowVersion,
                      channel: val(f, "channel"),
                      evidence: val(f, "evidence"),
                    },
                  });
                }}
              >
                <h3>Issue and release approved offer</h3>
                <Select name="channel" label="Offer release channel *">
                  <option value="PDF_DOWNLOAD">
                    HR PDF download · candidate delivery pending
                  </option>
                  <option value="MANUAL_DELIVERY">
                    Manual delivery with evidence
                  </option>
                </Select>
                <Text name="evidence" label="Release evidence or reference *" />
                <p>
                  SMTP offer delivery is not configured. No email will be sent.
                  Manual delivery confirmation requires an actual authorized
                  record.
                </p>
                <button className="primary" disabled={command.isPending}>
                  Generate and release approved offer
                </button>
              </form>
            )}
          {current.status === "RELEASED" &&
            permissions.has("recruitment.offer.record_response") && (
              <form
                className="panel"
                key={`response-${current.rowVersion}`}
                onSubmit={(e) => {
                  e.preventDefault();
                  const f = new FormData(e.currentTarget);
                  command.mutate({
                    action: "responses",
                    body: {
                      requestKey: responseKey,
                      version: current.rowVersion,
                      response: val(f, "response"),
                      responseDate: val(f, "date"),
                      source: val(f, "source"),
                      evidence: val(f, "evidence"),
                      remarks: val(f, "remarks"),
                    },
                  });
                }}
              >
                <h3>Record candidate response</h3>
                <Select name="response" label="Candidate response *">
                  <option value="ACCEPTED">Accepted</option>
                  <option value="DECLINED">
                    Declined · releases reservation
                  </option>
                </Select>
                <Text
                  name="date"
                  label="Candidate response date *"
                  type="date"
                  initial={localDate()}
                />
                <Text name="source" label="Response source *" />
                <Text
                  name="evidence"
                  label="Response evidence or reference *"
                />
                <Text
                  name="remarks"
                  label="Response remarks"
                  required={false}
                />
                <p>
                  Record an authenticated candidate response with evidence; this
                  does not mark the candidate joined.
                </p>
                <button className="primary" disabled={command.isPending}>
                  Save candidate response
                </button>
              </form>
            )}
          {!terminal && permissions.has("recruitment.offer.update") && (
            <form
              className="panel"
              key={`terminate-${current.rowVersion}`}
              onSubmit={(e) => {
                e.preventDefault();
                const f = new FormData(e.currentTarget);
                command.mutate({
                  action: val(f, "action"),
                  body: {
                    version: current.rowVersion,
                    reason: val(f, "reason"),
                  },
                });
              }}
            >
              <h3>Resolve offer obligation</h3>
              <Select name="action" label="Offer resolution action *">
                <option value="withdraw">Withdraw offer</option>
                {["APPROVED", "RELEASED"].includes(current.status) && (
                  <option value="expire">
                    Expire offer after its validity date
                  </option>
                )}
              </Select>
              <Text name="reason" label="Offer resolution reason *" />
              <p>
                This terminates the selected application and releases its
                reservation once. A converted employee cannot be resolved here.
              </p>
              <button className="secondary" disabled={command.isPending}>
                Apply offer resolution
              </button>
            </form>
          )}
        </>
      )}
      {command.error && <ErrorState error={command.error} />}{" "}
      {preview.error && <ErrorState error={preview.error} />}
      <Preview blob={blob} close={() => setBlob(null)} />
      {current.workflowId && permissions.has("workflow.view") && (
        <>
          <h3>Approval history for version {current.version}</h3>
          {approvals.error && <ErrorState error={approvals.error} />}
          <ul>
            {approvals.data?.map((entry, i) => (
              <li key={i}>
                Step {entry.step + 1} · {entry.action} · {entry.comments} ·{" "}
                {new Date(entry.created_at).toLocaleString()}
              </li>
            ))}
          </ul>
        </>
      )}
      {current.privateTerms && (
        <>
          <h3>Release and response evidence</h3>
          {evidence.error && <ErrorState error={evidence.error} />}
          <ul>
            {evidence.data?.releases.map((r, i) => (
              <li key={`release-${i}`}>
                v{r.version} · {r.channel} · {r.evidence} ·{" "}
                {new Date(r.created_at).toLocaleString()}
              </li>
            ))}
            {evidence.data?.responses.map((r, i) => (
              <li key={`response-${i}`}>
                v{r.version} · {r.response} on {r.response_date} · Source:{" "}
                {r.source} · Evidence: {r.evidence} · {r.remarks}
              </li>
            ))}
          </ul>
        </>
      )}
      <h3>Offer versions</h3>
      {versions.error && <ErrorState error={versions.error} />}
      <ul>
        {versions.data?.map((v) => (
          <li key={v.versionId}>
            v{v.version} · {v.status} · Joining {v.joiningDate}{" "}
            <button
              className="text-button"
              onClick={() => {
                setShown(v.versionId);
                setBlob(null);
                command.reset();
              }}
            >
              Review offer version {v.version}
            </button>
          </li>
        ))}
      </ul>
      <h3>Offer activity</h3>
      {history.error && <ErrorState error={history.error} />}
      <ul>
        {history.data?.map((h, i) => (
          <li key={i}>
            v{h.version} · {h.action} · {h.reason} ·{" "}
            {new Date(h.created_at).toLocaleString()}
          </li>
        ))}
      </ul>
    </section>
  );
}

function SalaryBreakdown({ calculation }: { calculation: SalaryResult }) {
  return (
    <>
      <div className="table-scroll">
        <table>
          <thead>
            <tr>
              <th>Pay component</th>
              <th>Type</th>
              <th>Amount</th>
            </tr>
          </thead>
          <tbody>
            {calculation.lines.map((line) => (
              <tr key={line.code}>
                <td>{line.name}</td>
                <td>{line.type}</td>
                <td>{line.amount.toFixed(2)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p>
        Gross {calculation.gross.toFixed(2)} · Deductions{" "}
        {calculation.deductions.toFixed(2)} · Net {calculation.net.toFixed(2)}
      </p>
    </>
  );
}

function OfferWizard({
  tenantId,
  permissions,
  prior,
  revision,
  done,
}: PeopleProps & {
  prior?: Offer;
  revision: boolean;
  done: (offer?: Offer) => void;
}) {
  const [step, setStep] = useState(0),
    form = useRef<HTMLFormElement>(null),
    initialized = useRef(prior?.selectionId ?? ""),
    [key] = useState(() => crypto.randomUUID());
  const [selectionId, setSelectionId] = useState(prior?.selectionId ?? ""),
    [terms, setTerms] = useState<Terms>(
      prior?.terms ?? {
        workLocationId: "",
        employeeCategoryId: null,
        reportingManagerId: null,
        probationStatus: "NOT_APPLICABLE",
        probationEndDate: null,
        workingArrangement: "",
      },
    );
  const [group, setGroup] = useState(
      prior?.privateTerms?.compensation.groupVersionId ?? "",
    ),
    [structure, setStructure] = useState(
      prior?.privateTerms?.compensation.structureVersionId ?? "",
    ),
    [amount, setAmount] = useState(
      String(prior?.privateTerms?.compensation.monthlyAmount ?? ""),
    ),
    [currency, setCurrency] = useState(
      prior?.privateTerms?.compensation.currency ?? "",
    );
  const [values, setValues] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      Object.entries(
        prior?.privateTerms?.compensation.componentValues ?? {},
      ).map(([k, v]) => [k, String(v)]),
    ),
  );
  const [joining, setJoining] = useState(prior?.joiningDate ?? ""),
    [issue, setIssue] = useState(prior?.issueDate ?? localDate()),
    [expiry, setExpiry] = useState(prior?.expiryDate ?? ""),
    [template, setTemplate] = useState(prior?.templateVersionId ?? ""),
    [route, setRoute] = useState(prior?.routeVersionId ?? "");
  const [remarks, setRemarks] = useState(
      prior?.privateTerms?.compensation.remarks ?? "",
    ),
    [additional, setAdditional] = useState(
      prior?.privateTerms?.compensation.additionalTerms ?? "",
    ),
    [reason, setReason] = useState(""),
    [blob, setBlob] = useState<Blob | null>(null);
  const selections = useQuery({
    queryKey: ["selection-offer-options", tenantId],
    queryFn: () =>
      api<Page<Selection>>(`${endpoint(tenantId)}/selections?size=100`),
  });
  const options = useQuery({
    queryKey: ["job-offer-options", tenantId, selectionId],
    staleTime: 0,
    enabled: !!selectionId,
    queryFn: () =>
      api<Options>(`${offerBase(tenantId)}/options/${selectionId}`),
  });
  const masters = useMasters(tenantId),
    managers = useQuery({
      queryKey: ["offer-manager-options", tenantId],
      enabled:
        permissions.has("employee.employment.view") &&
        permissions.has("employee.profile.view"),
      queryFn: () =>
        api<Page<Employee>>(`${base(tenantId)}/employees?size=100`),
    });
  const d = options.data,
    definitions = d?.payrollDefinitions ?? [],
    selectedStructure = definitions.find((v) => v.versionId === structure),
    items = selectedStructure?.configuration.structure?.items ?? [];
  useEffect(() => {
    if (d && !prior && initialized.current !== d.selection.id) {
      initialized.current = d.selection.id;
      setTerms((t) => ({ ...t, workLocationId: d.job.workLocationId }));
      setJoining(d.selection.proposedJoiningDate);
      setAmount(String(d.selection.compensation?.monthlyAmount ?? ""));
      setCurrency(d.selection.compensation?.currency ?? "");
    }
  }, [d, prior]);
  const input = () => ({
    requestKey: key,
    selectionId,
    joiningDate: joining,
    issueDate: issue,
    expiryDate: expiry,
    templateVersionId: template,
    routeVersionId: route,
    terms,
    compensation: {
      groupVersionId: group,
      structureVersionId: structure,
      monthlyAmount: amount,
      currency,
      basis: "MONTHLY_GROSS",
      componentValues: values,
      remarks,
      additionalTerms: additional,
    },
    reason,
    version: prior?.rowVersion ?? 0,
  });
  const prepare = useMutation({
    mutationFn: () =>
      writeApi<{
        privateTerms: { calculation: SalaryResult };
        pdfBase64: string;
      }>(`${offerBase(tenantId)}/draft-preview`, input()),
    onSuccess: (result) => {
      const bytes = Uint8Array.from(atob(result.pdfBase64), (c) =>
        c.charCodeAt(0),
      );
      setBlob(new Blob([bytes], { type: "application/pdf" }));
    },
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi<Offer>(
        `${offerBase(tenantId)}${prior ? `/${prior.id}${revision ? "/revisions" : ""}` : ""}`,
        input(),
        prior && !revision ? "PATCH" : "POST",
      ),
    onSuccess: done,
  });
  const move = (next: number) => {
    if (next > step && !form.current?.reportValidity()) return;
    setStep(next);
    prepare.reset();
    setBlob(null);
  };
  return (
    <form
      ref={form}
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        if (step < 4) {
          move(step + 1);
          return;
        }
        save.mutate();
      }}
    >
      <h2>
        {prior
          ? revision
            ? "Prepare revised offer"
            : "Edit offer draft"
          : "Create offer"}
      </h2>
      <p>
        Step {step + 1} of 5 ·{" "}
        {
          [
            "Candidate and position",
            "Employment terms",
            "Confidential compensation",
            "Letter template",
            "Review and save",
          ][step]
        }
      </p>
      {step === 0 && (
        <>
          <Field label="Selected candidate *">
            <select
              required
              disabled={!!prior}
              value={selectionId}
              onChange={(e) => {
                setSelectionId(e.target.value);
                setTerms((t) => ({ ...t, workLocationId: "" }));
                setGroup("");
                setStructure("");
                setTemplate("");
                setRoute("");
              }}
            >
              <option value="">Choose approved candidate selection</option>
              {selections.data?.items
                .filter(
                  (s) =>
                    s.id === prior?.selectionId ||
                    (s.status === "APPROVED" && !s.offerStarted),
                )
                .map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.candidateName} · {s.jobTitle}
                  </option>
                ))}
            </select>
          </Field>
          {d && (
            <p>
              {d.selection.candidateName} · {d.job.title} ·{" "}
              {masters.data?.designations.find(
                (m) => m.id === d.selection.proposedDesignationId,
              )?.name ?? d.selection.proposedDesignationId}
              <br />
              Entity{" "}
              {
                masters.data?.["legal-entities"].find(
                  (m) => m.id === d.job.legalEntityId,
                )?.name
              }{" "}
              · Branch{" "}
              {
                masters.data?.branches.find((m) => m.id === d.job.branchId)
                  ?.name
              }{" "}
              · Department{" "}
              {
                masters.data?.departments.find(
                  (m) => m.id === d.job.departmentId,
                )?.name
              }{" "}
              · Employment{" "}
              {
                masters.data?.["employment-types"].find(
                  (m) => m.id === d.job.employmentTypeId,
                )?.name
              }
              <br />
              The selected position is already reserved; this offer does not
              reserve another one.
            </p>
          )}
          <p>
            Lookup includes the latest 100 visible selections. Resolve missing
            templates or payroll configuration before creating an offer.
          </p>
        </>
      )}
      {step === 1 && (
        <>
          <Field label="Proposed joining date *">
            <input
              type="date"
              required
              value={joining}
              onChange={(e) => setJoining(e.target.value)}
            />
          </Field>
          <Field label="Work location *">
            <select
              required
              value={terms.workLocationId}
              onChange={(e) =>
                setTerms((t) => ({ ...t, workLocationId: e.target.value }))
              }
            >
              <option value="">Choose vacancy work location</option>
              {masters.data?.["work-locations"]
                .filter((m) => m.details.branchId === d?.job.branchId)
                .map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="Employee category">
            <select
              value={terms.employeeCategoryId ?? ""}
              onChange={(e) =>
                setTerms((t) => ({
                  ...t,
                  employeeCategoryId: e.target.value || null,
                }))
              }
            >
              <option value="">No category specified</option>
              {masters.data?.["employee-categories"].map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Reporting manager">
            <select
              value={terms.reportingManagerId ?? ""}
              onChange={(e) =>
                setTerms((t) => ({
                  ...t,
                  reportingManagerId: e.target.value || null,
                }))
              }
            >
              <option value="">Review during employee registration</option>
              {managers.data?.items
                .filter(
                  (m) =>
                    m.legalEntityId === d?.job.legalEntityId &&
                    m.employmentStatus === "ACTIVE",
                )
                .map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.displayName} · {m.employeeCode}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="Probation terms *">
            <select
              value={terms.probationStatus}
              onChange={(e) =>
                setTerms((t) => ({
                  ...t,
                  probationStatus: e.target.value,
                  probationEndDate: null,
                }))
              }
            >
              <option value="NOT_APPLICABLE">Not applicable</option>
              <option value="ON_PROBATION">On probation</option>
            </select>
          </Field>
          {terms.probationStatus === "ON_PROBATION" && (
            <Field label="Probation end date *">
              <input
                type="date"
                required
                value={terms.probationEndDate ?? ""}
                onChange={(e) =>
                  setTerms((t) => ({ ...t, probationEndDate: e.target.value }))
                }
              />
            </Field>
          )}
          <Field label="Working arrangement *">
            <input
              required
              maxLength={200}
              value={terms.workingArrangement}
              onChange={(e) =>
                setTerms((t) => ({ ...t, workingArrangement: e.target.value }))
              }
            />
          </Field>
        </>
      )}
      {step === 2 && (
        <>
          <p>
            Use published Phase 4 payroll definitions. Monthly gross must
            reconcile exactly to the server's canonical calculation.
          </p>
          <Field label="Payroll group version *">
            <select
              required
              value={group}
              onChange={(e) => {
                setGroup(e.target.value);
                setCurrency(
                  definitions.find((d) => d.versionId === e.target.value)
                    ?.configuration.group?.currency ?? "",
                );
              }}
            >
              <option value="">Choose payroll group</option>
              {definitions
                .filter((v) => v.kind === "GROUP")
                .map((v) => (
                  <option key={v.versionId} value={v.versionId}>
                    {v.name} v{v.version}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="Salary structure version *">
            <select
              required
              value={structure}
              onChange={(e) => {
                setStructure(e.target.value);
                setValues({});
              }}
            >
              <option value="">Choose salary structure</option>
              {definitions
                .filter((v) => v.kind === "STRUCTURE")
                .map((v) => (
                  <option key={v.versionId} value={v.versionId}>
                    {v.name} v{v.version}
                  </option>
                ))}
            </select>
          </Field>
          <Field label="Monthly gross amount *">
            <input
              type="number"
              min="0"
              step="0.01"
              required
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
            />
          </Field>
          <Field label="Payroll currency *">
            <input required readOnly value={currency} />
          </Field>
          {items.map((item) => {
            const c = definitions.find(
              (v) => v.versionId === item.componentVersionId,
            );
            return (
              <div key={item.componentVersionId}>
                {c?.configuration.component?.method === "FIXED" ? (
                  <Field label={`${c.name} amount override`}>
                    <input
                      type="number"
                      min="0"
                      step="0.0001"
                      placeholder={String(item.amount)}
                      value={values[c.code] ?? ""}
                      onChange={(e) =>
                        setValues((previous) => {
                          const next = { ...previous };
                          if (e.target.value) next[c.code] = e.target.value;
                          else delete next[c.code];
                          return next;
                        })
                      }
                    />
                  </Field>
                ) : (
                  <p>
                    {c?.name ?? item.componentVersionId} ·{" "}
                    {c?.configuration.component?.method ?? "Derived component"}
                  </p>
                )}
              </div>
            );
          })}
          <Field label="Compensation remarks">
            <textarea
              maxLength={1000}
              value={remarks}
              onChange={(e) => setRemarks(e.target.value)}
            />
          </Field>
          <Field label="Additional configured terms">
            <textarea
              maxLength={2000}
              value={additional}
              onChange={(e) => setAdditional(e.target.value)}
            />
          </Field>
        </>
      )}
      {step === 3 && (
        <>
          <Field label="Published offer template *">
            <select
              required
              value={template}
              onChange={(e) => setTemplate(e.target.value)}
            >
              <option value="">Choose published offer template</option>
              {d?.templates.map((t) => (
                <option key={t.versionId} value={t.versionId}>
                  {t.name} v{t.version} ·{" "}
                  {t.configuration.appearance.signatoryName}
                </option>
              ))}
            </select>
          </Field>
          {template && (
            <p>
              Approved signatory:{" "}
              {
                d?.templates.find((t) => t.versionId === template)
                  ?.configuration.appearance.signatoryName
              }{" "}
              ·{" "}
              {
                d?.templates.find((t) => t.versionId === template)
                  ?.configuration.appearance.signatoryDesignation
              }
            </p>
          )}
          <Field label="Offer issue date *">
            <input
              type="date"
              required
              value={issue}
              onChange={(e) => setIssue(e.target.value)}
            />
          </Field>
          <Field label="Offer validity date *">
            <input
              type="date"
              required
              value={expiry}
              onChange={(e) => setExpiry(e.target.value)}
            />
          </Field>
          <Field label="Offer approval route *">
            <select
              required
              value={route}
              onChange={(e) => setRoute(e.target.value)}
            >
              <option value="">Choose independent offer route</option>
              {d?.routes.map((r) => (
                <option key={r.version_id} value={r.version_id}>
                  {r.name} v{r.version}
                </option>
              ))}
            </select>
          </Field>
        </>
      )}
      {step === 4 && (
        <>
          <h3>Review offer terms</h3>
          <p>
            {d?.selection.candidateName} · {d?.job.title}
            <br />
            Joining {joining} · Issue {issue} · Valid until {expiry}
            <br />
            {terms.workingArrangement} · {terms.probationStatus}
            <br />
            Monthly gross {amount} {currency} · Template{" "}
            {d?.templates.find((t) => t.versionId === template)?.name}
            <br />
            Additional terms: {additional || "None"}
          </p>
          <Field label="Offer preparation or revision reason *">
            <textarea
              required
              maxLength={1000}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </Field>
          <button
            type="button"
            className="secondary"
            disabled={prepare.isPending || !reason}
            onClick={() => prepare.mutate()}
          >
            Validate salary and preview draft PDF
          </button>
          {prepare.data && (
            <SalaryBreakdown
              calculation={prepare.data.privateTerms.calculation}
            />
          )}
          <Preview blob={blob} close={() => setBlob(null)} />
          <p>
            Saving keeps a draft. Submit it from offer detail for independent
            approval. Revising replaces the current version, resets acceptance
            and requires reapproval while retaining one reservation.
          </p>
        </>
      )}
      {[
        selections.error,
        options.error,
        masters.error,
        managers.error,
        prepare.error,
        save.error,
      ].map((error, i) => error && <ErrorState key={i} error={error} />)}
      {options.isPending && selectionId && <Loading />}
      <div className="button-row">
        {step > 0 && (
          <button
            type="button"
            className="secondary"
            onClick={() => move(step - 1)}
          >
            Previous step
          </button>
        )}
        {step < 4 ? (
          <button
            className="primary"
            disabled={!selectionId || options.isPending}
          >
            Next step
          </button>
        ) : (
          <button className="primary" disabled={save.isPending}>
            Save offer draft
          </button>
        )}
        <button type="button" className="secondary" onClick={() => done()}>
          Cancel wizard
        </button>
      </div>
    </form>
  );
}
