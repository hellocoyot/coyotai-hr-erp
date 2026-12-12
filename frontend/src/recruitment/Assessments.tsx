import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Member } from "../operations/types";
import {
  Text,
  Select,
  Pager,
  DefinitionOptions,
  endpoint,
  useDefinitions,
  val,
} from "./shared";
import type {
  Assessment,
  AssessmentTemplate,
  Application,
  Definition,
  Page,
} from "./types";
export function AssessmentConfiguration({ tenantId }: { tenantId: string }) {
  const definitions = useDefinitions(tenantId);
  const [editing, setEditing] = useState<Definition | null | undefined>();
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>Assessment templates</h2>
        <button className="secondary" onClick={() => setEditing(null)}>
          Create assessment template
        </button>
      </div>
      <p>
        Configure the assessment type, criteria, maximum marks, passing
        threshold and duration. This records evaluations; it does not administer
        online examinations.
      </p>
      {definitions.isPending ? (
        <Loading />
      ) : definitions.error ? (
        <ErrorState error={definitions.error} />
      ) : (
        <ul>
          {definitions.data
            .filter((d) => d.kind === "ASSESSMENT")
            .map((d) => (
              <li key={d.versionId}>
                {d.name} · {d.code} v{d.version} ·{" "}
                {d.configuration.assessment?.type}{" "}
                {!definitions.data.some(
                  (other) => other.id === d.id && other.version > d.version,
                ) && (
                  <button className="text-button" onClick={() => setEditing(d)}>
                    Revise assessment template
                  </button>
                )}
              </li>
            ))}
        </ul>
      )}
      {editing !== undefined && (
        <AssessmentDefinitionForm
          key={editing?.versionId ?? "new"}
          tenantId={tenantId}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void definitions.refetch();
          }}
        />
      )}
    </section>
  );
}
function AssessmentDefinitionForm({
  tenantId,
  prior,
  done,
}: {
  tenantId: string;
  prior: Definition | null;
  done: () => void;
}) {
  const template = prior?.configuration.assessment;
  const [criteria, setCriteria] = useState(
    () =>
      template?.criteria ?? [
        { code: "", name: "", maximum: 100, commentRequired: true },
      ],
  );
  const [keys, setKeys] = useState(() =>
    criteria.map(() => crypto.randomUUID()),
  );
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/definitions${prior ? `/${prior.id}/versions` : ""}`,
        {
          kind: "ASSESSMENT",
          code: val(f, "code"),
          name: val(f, "name"),
          effectiveFrom: val(f, "effective"),
          expectedVersion: prior?.version ?? 0,
          configuration: {
            assessment: {
              type: val(f, "type"),
              totalMarks: Number(val(f, "total")),
              passingMarks: Number(val(f, "passing")),
              durationMinutes: Number(val(f, "duration")),
              criteria,
            },
          },
        },
      ),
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
        <Text
          name="code"
          label="Assessment code *"
          initial={prior?.code}
          readOnly={!!prior}
        />
        <Text name="name" label="Assessment name *" initial={prior?.name} />
        <Text
          name="effective"
          label="Assessment effective date *"
          type="date"
        />
        <Text name="type" label="Assessment type *" initial={template?.type} />
        <Text
          name="total"
          label="Total marks *"
          type="number"
          initial={template?.totalMarks ?? 100}
        />
        <Text
          name="passing"
          label="Passing marks *"
          type="number"
          initial={template?.passingMarks ?? 60}
        />
        <Text
          name="duration"
          label="Duration in minutes *"
          type="number"
          initial={template?.durationMinutes ?? 60}
        />
      </div>
      <h3>Assessment criteria</h3>
      {criteria.map((c, index) => (
        <div className="form-grid" key={keys[index]}>
          <Field label={`Assessment criterion ${index + 1} code *`}>
            <input
              required
              pattern="[A-Z][A-Z0-9_]{1,39}"
              value={c.code}
              onChange={(e) =>
                setCriteria(
                  criteria.map((v, i) =>
                    i === index
                      ? { ...v, code: e.target.value.toUpperCase() }
                      : v,
                  ),
                )
              }
            />
          </Field>
          <Field label={`Assessment criterion ${index + 1} name *`}>
            <input
              required
              maxLength={200}
              value={c.name}
              onChange={(e) =>
                setCriteria(
                  criteria.map((v, i) =>
                    i === index ? { ...v, name: e.target.value } : v,
                  ),
                )
              }
            />
          </Field>
          <Field label={`Assessment criterion ${index + 1} maximum marks *`}>
            <input
              required
              type="number"
              min="0.01"
              step="0.01"
              value={c.maximum}
              onChange={(e) =>
                setCriteria(
                  criteria.map((v, i) =>
                    i === index ? { ...v, maximum: Number(e.target.value) } : v,
                  ),
                )
              }
            />
          </Field>
          <label>
            <input
              type="checkbox"
              checked={c.commentRequired}
              onChange={(e) =>
                setCriteria(
                  criteria.map((v, i) =>
                    i === index
                      ? { ...v, commentRequired: e.target.checked }
                      : v,
                  ),
                )
              }
            />{" "}
            Evidence required
          </label>
          <button
            className="text-button"
            type="button"
            disabled={criteria.length === 1}
            onClick={() => {
              setCriteria(criteria.filter((_, i) => i !== index));
              setKeys(keys.filter((_, i) => i !== index));
            }}
          >
            Remove assessment criterion
          </button>
        </div>
      ))}
      <button
        className="secondary"
        type="button"
        disabled={criteria.length >= 30}
        onClick={() => {
          setCriteria([
            ...criteria,
            { code: "", name: "", maximum: 1, commentRequired: true },
          ]);
          setKeys([...keys, crypto.randomUUID()]);
        }}
      >
        Add assessment criterion
      </button>
      <p>
        Criterion maximum marks must sum exactly to total marks. Passing marks
        cannot exceed that total.
      </p>
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Publish assessment template
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
export function Assessments({ tenantId, permissions }: PeopleProps) {
  const [page, setPage] = useState(0),
    [mine, setMine] = useState(
      !permissions.has("recruitment.assessment.manage"),
    ),
    [creating, setCreating] = useState(false),
    [selected, setSelected] = useState<Assessment>();
  const list = useQuery({
    queryKey: ["assessments", tenantId, page, mine],
    queryFn: () =>
      api<Page<Assessment>>(
        `${endpoint(tenantId)}/assessments?page=${page}&mine=${mine}`,
      ),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ASSESSMENTS</div>
          <h1>Candidate assessments</h1>
          <p className="intro">
            Assign configured tests and retain each evaluator's immutable
            result, including failed attempts and retests.
          </p>
        </div>
        {permissions.has("recruitment.assessment.manage") &&
          permissions.has("recruitment.candidate.view") && (
            <button className="primary" onClick={() => setCreating(!creating)}>
              Assign assessment
            </button>
          )}
      </div>
      <label>
        <input
          type="checkbox"
          checked={mine}
          onChange={(e) => {
            setMine(e.target.checked);
            setPage(0);
            setSelected(undefined);
          }}
        />{" "}
        My evaluator assignments
      </label>
      {creating && (
        <AssignmentForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void list.refetch();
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
                  <th>Candidate and vacancy</th>
                  <th>Schedule</th>
                  <th>Required</th>
                  <th>Outcome</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((a) => (
                  <tr key={a.id}>
                    <td>
                      {a.candidateName}
                      <small>
                        {a.candidateCode} · {a.jobTitle}
                      </small>
                    </td>
                    <td>
                      {new Date(a.startAt).toLocaleString(undefined, {
                        timeZone: a.timeZone,
                      })}
                      <small>{a.timeZone}</small>
                    </td>
                    <td>{a.mandatory ? "Yes" : "No"}</td>
                    <td>
                      <Status value={a.outcome} />
                      <small>{a.status}</small>
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => setSelected(a)}
                      >
                        Assessment details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!list.data.items.length && (
            <p>No assessments match your authorized filter.</p>
          )}
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </section>
      )}
      {selected && (
        <AssessmentDetail
          key={selected.id}
          tenantId={tenantId}
          permissions={permissions}
          selected={selected}
          close={() => setSelected(undefined)}
          changed={() => {
            void list.refetch();
          }}
        />
      )}
    </>
  );
}
function AssignmentForm({
  tenantId,
  done,
}: {
  tenantId: string;
  done: () => void;
}) {
  const definitions = useDefinitions(tenantId);
  const [application, setApplication] = useState(""),
    [key] = useState(() => crypto.randomUUID());
  const applications = useQuery({
      queryKey: ["interview-application-options", tenantId],
      queryFn: () =>
        api<Page<Application>>(`${endpoint(tenantId)}/applications?size=100`),
    }),
    members = useQuery({
      queryKey: ["members", tenantId],
      queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
    });
  const previous = useQuery({
    queryKey: ["assessment-retest-options", tenantId, application],
    queryFn: () =>
      api<Page<Assessment>>(
        `${endpoint(tenantId)}/assessments?applicationId=${application}&size=100`,
      ),
    enabled: !!application,
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/assessments`, {
        requestKey: key,
        applicationId: application,
        templateVersionId: val(f, "template"),
        evaluatorId: val(f, "evaluator"),
        localStart: val(f, "start"),
        localEnd: val(f, "end"),
        timeZone: val(f, "zone"),
        mandatory: f.has("mandatory"),
        instructions: val(f, "instructions"),
        supersedesId: val(f, "supersedes") || null,
      }),
    onSuccess: done,
  });
  if (definitions.isPending || applications.isPending || members.isPending)
    return <Loading />;
  const lookupError = definitions.error || applications.error || members.error;
  if (lookupError) return <ErrorState error={lookupError} />;
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>Assign candidate assessment</h2>
      <div className="form-grid">
        <Field label="Assessment application *">
          <select
            required
            value={application}
            onChange={(e) => setApplication(e.target.value)}
          >
            <option value="">Choose active application</option>
            {applications.data.items
              .filter((a) => ["STANDARD", "HOLD"].includes(a.stageKind))
              .map((a) => (
                <option key={a.id} value={a.id}>
                  {a.candidateCode} · {a.candidateName} · {a.jobTitle}
                </option>
              ))}
          </select>
        </Field>
        <Select name="template" label="Assessment template version *">
          <DefinitionOptions definitions={definitions.data} kind="ASSESSMENT" />
        </Select>
        <Select name="evaluator" label="Assigned evaluator *">
          {members.data.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Text
          name="start"
          label="Assessment local start *"
          type="datetime-local"
        />
        <Text name="end" label="Assessment local end *" type="datetime-local" />
        <Text
          name="zone"
          label="Assessment IANA time zone *"
          initial={Intl.DateTimeFormat().resolvedOptions().timeZone}
        />
        <Select
          name="supersedes"
          label="Retest for failed/cancelled attempt"
          required={false}
        >
          {previous.data?.items
            .filter((a) => ["FAILED", "CANCELLED"].includes(a.outcome))
            .map((a) => (
              <option key={a.id} value={a.id}>
                {a.candidateCode} · {a.outcome} ·{" "}
                {new Date(a.startAt).toLocaleString()}
              </option>
            ))}
        </Select>
      </div>
      <label>
        <input type="checkbox" name="mandatory" defaultChecked /> Required
        assessment
      </label>
      <Field label="Assessment instructions">
        <textarea name="instructions" maxLength={4000} />
      </Field>
      <p>
        Assignment lookup includes the latest 100 visible records. Retests
        preserve the original result and cannot remove a mandatory obligation.
      </p>
      {previous.error && <ErrorState error={previous.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Save assessment assignment
        </button>
        <button className="secondary" type="button" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
type AssessmentDetailData = {
  assessment: Assessment;
  template: Definition;
  results: {
    id: string;
    marks: string;
    total: number;
    passed: boolean;
    comments: string;
    created_at: string;
  }[];
  canEvaluate: boolean;
};
function AssessmentDetail({
  tenantId,
  permissions,
  selected,
  close,
  changed,
}: PeopleProps & {
  selected: Assessment;
  close: () => void;
  changed: () => void;
}) {
  const [historyPage, setHistoryPage] = useState(0);
  const detail = useQuery({
    queryKey: ["assessment-detail", tenantId, selected.id, selected.version],
    queryFn: () =>
      api<AssessmentDetailData>(
        `${endpoint(tenantId)}/assessments/${selected.id}`,
      ),
    refetchOnMount: "always",
  });
  const history = useQuery({
    queryKey: [
      "assessment-history",
      tenantId,
      selected.id,
      detail.data?.assessment.version,
      historyPage,
    ],
    queryFn: () =>
      api<Page<{ action: string; reason: string; created_at: string }>>(
        `${endpoint(tenantId)}/assessments/${selected.id}/history?page=${historyPage}`,
      ),
  });
  const refresh = () => {
    void detail.refetch();
    void history.refetch();
    changed();
  };
  if (detail.isPending) return <Loading />;
  if (detail.error) return <ErrorState error={detail.error} />;
  const d = detail.data,
    a = d.assessment,
    t = d.template.configuration.assessment;
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>
          {a.candidateName} · {d.template.name}
        </h2>
        <button className="text-button" onClick={close}>
          Close assessment
        </button>
      </div>
      <p>
        <Status value={a.outcome} /> · {a.jobTitle} ·{" "}
        {a.mandatory ? "Required" : "Optional"}
      </p>
      <p>
        {new Date(a.startAt).toLocaleString(undefined, {
          timeZone: a.timeZone,
        })}{" "}
        —{" "}
        {new Date(a.endAt).toLocaleString(undefined, { timeZone: a.timeZone })}{" "}
        · {a.timeZone}
      </p>
      <p>{a.instructions}</p>
      <p>
        Frozen template v{d.template.version} · {t?.type} · Maximum{" "}
        {t?.totalMarks}, pass {t?.passingMarks}.{" "}
        {a.supersedesId &&
          "This assignment replaces a preserved failed/cancelled attempt."}
      </p>
      {permissions.has("recruitment.assessment.manage") &&
        a.status === "ASSIGNED" && (
          <AssessmentActions
            key={`actions-${a.id}-${a.version}`}
            tenantId={tenantId}
            assessment={a}
            changed={refresh}
          />
        )}{" "}
      {d.canEvaluate && t && (
        <AssessmentResultForm
          key={`result-${a.id}-${a.version}`}
          tenantId={tenantId}
          assessment={a}
          template={t}
          changed={refresh}
        />
      )}
      <h3>Authorized result details</h3>
      {d.results.length ? (
        <ul>
          {d.results.map((r) => (
            <li key={r.id}>
              <strong>
                {r.total}/{t?.totalMarks} · {r.passed ? "Passed" : "Failed"}
              </strong>
              <p>{r.comments}</p>
              <ul>
                {Object.entries(
                  JSON.parse(r.marks) as Record<
                    string,
                    { value: number; comment: string }
                  >,
                ).map(([code, m]) => (
                  <li key={code}>
                    {code}: {m.value} · {m.comment}
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      ) : (
        <p>No submitted result details are visible to your role.</p>
      )}
      <h3>Assessment activity</h3>
      {history.error && <ErrorState error={history.error} />}{" "}
      {history.data?.items.map((h, i) => (
        <p key={i}>
          {h.action} · {h.reason}
          <small>{new Date(h.created_at).toLocaleString()}</small>
        </p>
      ))}
      {history.data && (
        <Pager
          page={historyPage}
          size={25}
          total={history.data.total}
          change={setHistoryPage}
        />
      )}
    </section>
  );
}
function AssessmentActions({
  tenantId,
  assessment: a,
  changed,
}: {
  tenantId: string;
  assessment: Assessment;
  changed: () => void;
}) {
  const cancel = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/assessments/${a.id}/cancel`, {
        version: a.version,
        reason: val(f, "reason"),
      }),
    onSuccess: changed,
  });
  const reschedule = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/assessments/${a.id}/reschedule`, {
        version: a.version,
        localStart: val(f, "start"),
        localEnd: val(f, "end"),
        timeZone: val(f, "zone"),
        instructions: val(f, "instructions"),
        reason: val(f, "reason"),
      }),
    onSuccess: changed,
  });
  return (
    <>
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault();
          cancel.mutate(new FormData(e.currentTarget));
        }}
      >
        <h3>Cancel unevaluated assessment</h3>
        <Text name="reason" label="Assessment cancellation reason *" />
        {cancel.error && <ErrorState error={cancel.error} />}
        <button className="secondary" disabled={cancel.isPending}>
          Cancel assessment assignment
        </button>
      </form>
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault();
          reschedule.mutate(new FormData(e.currentTarget));
        }}
      >
        <h3>Reschedule assessment</h3>
        <div className="form-grid">
          <Text
            name="start"
            label="Revised assessment start *"
            type="datetime-local"
          />
          <Text
            name="end"
            label="Revised assessment end *"
            type="datetime-local"
          />
          <Text
            name="zone"
            label="Revised assessment time zone *"
            initial={a.timeZone}
          />
        </div>
        <Field label="Revised assessment instructions">
          <textarea
            name="instructions"
            defaultValue={a.instructions}
            maxLength={4000}
          />
        </Field>
        <Text name="reason" label="Assessment rescheduling reason *" />
        {reschedule.error && <ErrorState error={reschedule.error} />}
        <button className="secondary" disabled={reschedule.isPending}>
          Save assessment schedule revision
        </button>
      </form>
    </>
  );
}
function AssessmentResultForm({
  tenantId,
  assessment: a,
  template: t,
  changed,
}: {
  tenantId: string;
  assessment: Assessment;
  template: AssessmentTemplate;
  changed: () => void;
}) {
  const [key] = useState(() => crypto.randomUUID());
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/assessments/${a.id}/results`, {
        requestKey: key,
        version: a.version,
        marks: Object.fromEntries(
          t.criteria.map((c) => [
            c.code,
            {
              value: Number(val(f, `mark:${c.code}`)),
              comment: val(f, `evidence:${c.code}`),
            },
          ]),
        ),
        comments: val(f, "comments"),
      }),
    onSuccess: changed,
  });
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h3>My assessment evaluation</h3>
      {t.criteria.map((c) => (
        <div className="form-grid" key={c.code}>
          <Field label={`${c.name} marks *`}>
            <input
              name={`mark:${c.code}`}
              required
              type="number"
              min={0}
              max={c.maximum}
              step="0.01"
            />
          </Field>
          <Field label={`${c.name} evidence${c.commentRequired ? " *" : ""}`}>
            <textarea
              name={`evidence:${c.code}`}
              required={c.commentRequired}
              maxLength={2000}
            />
          </Field>
          <p>Maximum: {c.maximum}</p>
        </div>
      ))}
      <Field label="Evaluator comments *">
        <textarea name="comments" required maxLength={4000} />
      </Field>
      <p>
        Submission preserves the total, pass/fail outcome and evidence
        permanently. Record a retest instead of changing a submitted result.
      </p>
      {save.error && <ErrorState error={save.error} />}
      <button className="primary" disabled={save.isPending}>
        Submit immutable assessment result
      </button>
    </form>
  );
}
