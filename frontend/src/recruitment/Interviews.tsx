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
  Interview,
  Application,
  Definition,
  Page,
  Scorecard,
} from "./types";
type Detail = {
  interview: Interview;
  round: Definition;
  scorecard: Definition;
  panel: { membership_id: string; display_name: string }[];
  receipts: { membership_id: string; submitted_at: string }[];
  evaluations: {
    id: string;
    membership_id: string;
    ratings: string;
    score: number;
    recommendation: string;
    feedback: string;
    created_at: string;
  }[];
  myMembershipId: string;
  canEvaluate: boolean;
};
const showTime = (value: string, zone: string) =>
  new Date(value).toLocaleString(undefined, { timeZone: zone });
function localTime(value: string, zone: string) {
  return new Date(value)
    .toLocaleString("sv-SE", {
      timeZone: zone,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    })
    .replace(" ", "T");
}
export function Interviews({ tenantId, permissions }: PeopleProps) {
  const [page, setPage] = useState(0),
    [mine, setMine] = useState(
      !permissions.has("recruitment.interview.schedule"),
    ),
    [creating, setCreating] = useState(false),
    [selected, setSelected] = useState<Interview>();
  const list = useQuery({
    queryKey: ["recruitment-interviews", tenantId, page, mine],
    queryFn: () =>
      api<Page<Interview>>(
        `${endpoint(tenantId)}/interviews?page=${page}&mine=${mine}`,
      ),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">INTERVIEWS AND EVALUATIONS</div>
          <h1>Interview schedule</h1>
          <p className="intro">
            Schedule rounds, record attendance and collect each assigned
            interviewer's frozen scorecard.
          </p>
        </div>
        {permissions.has("recruitment.interview.schedule") &&
          permissions.has("recruitment.candidate.view") && (
            <button className="primary" onClick={() => setCreating(!creating)}>
              Schedule interview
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
        My assigned interviews
      </label>
      {creating && (
        <ScheduleForm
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
                  <th>Round</th>
                  <th>Interview time</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((i) => (
                  <tr key={i.id}>
                    <td>
                      {i.candidateName}
                      <small>
                        {i.candidateCode} · {i.jobTitle}
                      </small>
                    </td>
                    <td>
                      {i.title}
                      <small>
                        {i.mandatory ? "Required round" : "Optional round"}
                      </small>
                    </td>
                    <td>
                      {showTime(i.startAt, i.timeZone)} —{" "}
                      {showTime(i.endAt, i.timeZone)}
                      <small>
                        {i.timeZone} · {i.mode.replaceAll("_", " ")}
                      </small>
                    </td>
                    <td>
                      <Status value={i.status} />
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => setSelected(i)}
                      >
                        Interview details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!list.data.items.length && (
            <p>No interviews match your authorized assignment filter.</p>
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
        <InterviewDetail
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
function ScheduleForm({
  tenantId,
  done,
}: {
  tenantId: string;
  done: () => void;
}) {
  const definitions = useDefinitions(tenantId);
  const [application, setApplication] = useState(""),
    [search, setSearch] = useState(""),
    [key] = useState(() => crypto.randomUUID());
  const applications = useQuery({
    queryKey: ["interview-application-options", tenantId],
    queryFn: () =>
      api<Page<Application>>(`${endpoint(tenantId)}/applications?size=100`),
  });
  const members = useQuery({
    queryKey: ["members", tenantId],
    queryFn: () => api<Member[]>(`${base(tenantId)}/identity/memberships`),
  });
  const previous = useQuery({
    queryKey: ["interview-replacements", tenantId, application],
    queryFn: () =>
      api<Page<Interview>>(
        `${endpoint(tenantId)}/interviews?applicationId=${application}&size=100`,
      ),
    enabled: !!application,
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/interviews`, {
        requestKey: key,
        applicationId: application,
        roundVersionId: val(f, "round"),
        title: val(f, "title"),
        localStart: val(f, "start"),
        localEnd: val(f, "end"),
        timeZone: val(f, "zone"),
        mode: val(f, "mode"),
        location: val(f, "location"),
        interviewers: f.getAll("panel"),
        coordinatorId: val(f, "coordinator"),
        instructions: val(f, "instructions"),
        supersedesId: val(f, "supersedes") || null,
      }),
    onSuccess: done,
  });
  if (definitions.isPending || members.isPending || applications.isPending)
    return <Loading />;
  const lookupError = definitions.error || members.error || applications.error;
  if (lookupError) return <ErrorState error={lookupError} />;
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>Schedule candidate interview</h2>
      <Field label="Find application in current lookup">
        <input value={search} onChange={(e) => setSearch(e.target.value)} />
      </Field>
      <div className="form-grid">
        <Field label="Candidate application *">
          <select
            required
            value={application}
            onChange={(e) => setApplication(e.target.value)}
          >
            <option value="">Choose active application</option>
            {applications.data.items
              .filter(
                (a) =>
                  ["STANDARD", "HOLD"].includes(a.stageKind) &&
                  `${a.candidateName} ${a.candidateCode} ${a.jobTitle}`
                    .toLowerCase()
                    .includes(search.toLowerCase()),
              )
              .map((a) => (
                <option key={a.id} value={a.id}>
                  {a.candidateCode} · {a.candidateName} · {a.jobTitle}
                </option>
              ))}
          </select>
        </Field>
        <Select name="round" label="Interview round version *">
          <DefinitionOptions definitions={definitions.data} kind="ROUND" />
        </Select>
        <Text name="title" label="Interview title *" />
        <Text name="start" label="Local start *" type="datetime-local" />
        <Text name="end" label="Local end *" type="datetime-local" />
        <Text
          name="zone"
          label="IANA time zone *"
          initial={Intl.DateTimeFormat().resolvedOptions().timeZone}
        />
        <Select name="mode" label="Interview mode *">
          <option value="IN_PERSON">In person</option>
          <option value="ONLINE">Online</option>
          <option value="PHONE">Phone</option>
        </Select>
        <Text name="location" label="Location or meeting link *" />
        <Select name="coordinator" label="Coordinator *">
          {members.data.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </Select>
        <Select
          name="supersedes"
          label="Replacement for cancelled/no-show round"
          required={false}
        >
          {previous.data?.items
            .filter((i) => ["CANCELLED", "NO_SHOW"].includes(i.status))
            .map((i) => (
              <option key={i.id} value={i.id}>
                {i.title} · {showTime(i.startAt, i.timeZone)}
              </option>
            ))}
        </Select>
      </div>
      <Field label="Assigned interviewers *">
        <select
          name="panel"
          multiple
          required
          size={Math.min(6, Math.max(2, members.data.length))}
        >
          {members.data.map((m) => (
            <option key={m.id} value={m.id}>
              {m.name}
            </option>
          ))}
        </select>
      </Field>
      <p>
        Each interviewer must have evaluation permission; the coordinator needs
        scheduling permission. Conflicting candidate or panel schedules are
        rejected. The application/replacement lookup includes the latest 100
        visible records.
      </p>
      <Field label="Interview instructions">
        <textarea name="instructions" maxLength={4000} />
      </Field>
      {previous.error && <ErrorState error={previous.error} />}{" "}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Save interview schedule
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
function InterviewDetail({
  tenantId,
  permissions,
  selected,
  close,
  changed,
}: PeopleProps & {
  selected: Interview;
  close: () => void;
  changed: () => void;
}) {
  const [historyPage, setHistoryPage] = useState(0);
  const detail = useQuery({
    queryKey: ["interview-detail", tenantId, selected.id, selected.version],
    queryFn: () =>
      api<Detail>(`${endpoint(tenantId)}/interviews/${selected.id}`),
    refetchOnMount: "always",
  });
  const history = useQuery({
    queryKey: [
      "interview-history",
      tenantId,
      selected.id,
      detail.data?.interview.version,
      historyPage,
    ],
    queryFn: () =>
      api<Page<{ action: string; reason: string; created_at: string }>>(
        `${endpoint(tenantId)}/interviews/${selected.id}/history?page=${historyPage}`,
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
    i = d.interview,
    card = d.scorecard.configuration.scorecard;
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>
          {i.title} · {i.candidateName}
        </h2>
        <button className="text-button" onClick={close}>
          Close interview
        </button>
        <button type="button" className="text-button" onClick={refresh}>
          Refresh interview details
        </button>
      </div>
      <p>
        <Status value={i.status} /> · {showTime(i.startAt, i.timeZone)} —{" "}
        {showTime(i.endAt, i.timeZone)} · {i.timeZone}
      </p>
      <p>
        {i.jobTitle} · {i.mode.replaceAll("_", " ")} · {i.location}
      </p>
      <p>{i.instructions}</p>
      {i.communicationInProgress && (
        <p>
          An invitation is being sent. Its send must finish or be recovered
          before this schedule can change.
        </p>
      )}
      {i.status === "SCHEDULED" &&
        permissions.has("recruitment.interview.schedule") &&
        permissions.has("recruitment.communication.send") &&
        permissions.has("recruitment.communication.view") &&
        permissions.has("recruitment.candidate.manage") && (
          <InterviewInvitation
            key={`invitation-${i.id}-${i.version}`}
            tenantId={tenantId}
            interview={i}
          />
        )}
      <p>
        Frozen round: {d.round.name} v{d.round.version}; scorecard:{" "}
        {d.scorecard.name} v{d.scorecard.version}. Submitted scorecards:{" "}
        {d.receipts.length}/{i.panelCount}.
      </p>
      <ul>
        {d.panel.map((p) => (
          <li key={p.membership_id}>
            {p.display_name} ·{" "}
            {d.receipts.some((r) => r.membership_id === p.membership_id)
              ? "Submitted"
              : "Awaiting scorecard"}
          </li>
        ))}
      </ul>
      {permissions.has("recruitment.interview.schedule") &&
        permissions.has("recruitment.candidate.view") && (
          <InterviewActions
            key={`actions-${i.id}-${i.version}`}
            tenantId={tenantId}
            interview={i}
            changed={refresh}
          />
        )}
      {d.canEvaluate && card && (
        <EvaluationForm
          key={`evaluation-${i.id}-${i.version}`}
          tenantId={tenantId}
          interview={i}
          card={card}
          changed={refresh}
        />
      )}
      <h3>Authorized evaluation feedback</h3>
      <p>
        Interviewers can see their own submitted feedback. Reviewing other
        interviewers' feedback requires evaluation-review permission.
      </p>
      {d.evaluations.length ? (
        <ul>
          {d.evaluations.map((e) => (
            <li key={e.id}>
              <strong>
                {e.recommendation} · {e.score}
              </strong>
              <p>{e.feedback}</p>
              <ul>
                {Object.entries(
                  JSON.parse(e.ratings) as Record<
                    string,
                    { value: number; comment: string }
                  >,
                ).map(([code, r]) => (
                  <li key={code}>
                    {code}: {r.value} · {r.comment}
                  </li>
                ))}
              </ul>
              <small>{new Date(e.created_at).toLocaleString()}</small>
            </li>
          ))}
        </ul>
      ) : (
        <p>No submitted evaluation is visible to your role.</p>
      )}
      <h3>Interview activity</h3>
      {history.error && <ErrorState error={history.error} />}{" "}
      {history.data?.items.map((h, n) => (
        <p key={n}>
          <strong>{h.action.replaceAll("_", " ")}</strong> · {h.reason}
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
function InterviewInvitation({
  tenantId,
  interview,
}: {
  tenantId: string;
  interview: Interview;
}) {
  const [key] = useState(() => crypto.randomUUID());
  const templates = useQuery({
    queryKey: ["email-templates", tenantId],
    queryFn: () =>
      api<{ id: string; name: string; version: number; kind: string }[]>(
        `${base(tenantId)}/notifications/email-templates`,
      ),
  });
  const queue = useMutation({
    mutationFn: (f: FormData) =>
      writeApi<{
        id: string;
        recipient: string;
        subject: string;
        body: string;
        status: string;
      }>(`${endpoint(tenantId)}/interviews/${interview.id}/invitation`, {
        requestKey: key,
        templateId: val(f, "template"),
        version: interview.version,
      }),
  });
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        queue.mutate(new FormData(e.currentTarget));
      }}
    >
      <h3>Prepare candidate interview invitation</h3>
      <p>
        The invitation uses this interview's verified date, time zone and
        location. A changed schedule requires a new invitation. Preparation
        queues a message for review; it does not send email.
      </p>
      <Select name="template" label="Interview invitation template *">
        {templates.data
          ?.filter((t) => t.kind === "INTERVIEW")
          .map((t) => (
            <option key={t.id} value={t.id}>
              {t.name} v{t.version}
            </option>
          ))}
      </Select>
      {templates.error && <ErrorState error={templates.error} />}{" "}
      {queue.error && <ErrorState error={queue.error} />}
      <button
        className="secondary"
        disabled={
          queue.isPending ||
          queue.isSuccess ||
          templates.isPending ||
          interview.communicationInProgress
        }
      >
        Prepare verified invitation
      </button>
      {queue.data && (
        <section>
          <p role="status">
            Invitation {queue.data.status.toLowerCase()} for{" "}
            {queue.data.recipient}
          </p>
          <h4>{queue.data.subject}</h4>
          <p style={{ whiteSpace: "pre-wrap" }}>{queue.data.body}</p>
          <p>
            Open this candidate's communication history to review and dispatch
            the queued message.
          </p>
        </section>
      )}
    </form>
  );
}
function InterviewActions({
  tenantId,
  interview: i,
  changed,
}: {
  tenantId: string;
  interview: Interview;
  changed: () => void;
}) {
  const action = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/interviews/${i.id}/actions`, {
        version: i.version,
        action: val(f, "action"),
        reason: val(f, "reason"),
      }),
    onSuccess: changed,
  });
  const reschedule = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/interviews/${i.id}/reschedule`, {
        version: i.version,
        localStart: val(f, "start"),
        localEnd: val(f, "end"),
        timeZone: val(f, "zone"),
        location: val(f, "location"),
        reason: val(f, "reason"),
      }),
    onSuccess: changed,
  });
  return (
    <>
      {["SCHEDULED", "HELD"].includes(i.status) && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            action.mutate(new FormData(e.currentTarget));
          }}
        >
          <h3>Record interview action</h3>
          <Select name="action" label="Interview action *">
            {(i.status === "SCHEDULED"
              ? ["HELD", "NO_SHOW", "CANCELLED"]
              : ["REQUEST_EVALUATION", "COMPLETED", "CANCELLED"]
            ).map((a) => (
              <option key={a}>{a}</option>
            ))}
          </Select>
          <Text name="reason" label="Interview action reason *" />
          <p>
            Attendance is recorded after the interview ends. Completion requires
            every panel member's scorecard; submitted scorecards prevent
            cancellation.
          </p>
          {action.error && <ErrorState error={action.error} />}
          <button className="primary" disabled={action.isPending}>
            Save interview action
          </button>
        </form>
      )}
      {i.status === "SCHEDULED" && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            reschedule.mutate(new FormData(e.currentTarget));
          }}
        >
          <h3>Reschedule interview</h3>
          <div className="form-grid">
            <Text
              name="start"
              label="Revised local start *"
              type="datetime-local"
              initial={localTime(i.startAt, i.timeZone)}
            />
            <Text
              name="end"
              label="Revised local end *"
              type="datetime-local"
              initial={localTime(i.endAt, i.timeZone)}
            />
            <Text
              name="zone"
              label="Revised IANA time zone *"
              initial={i.timeZone}
            />
            <Text
              name="location"
              label="Revised location *"
              initial={i.location}
            />
          </div>
          <Text name="reason" label="Rescheduling reason *" />
          {reschedule.error && <ErrorState error={reschedule.error} />}
          <button className="secondary" disabled={reschedule.isPending}>
            Save revised interview time
          </button>
        </form>
      )}
    </>
  );
}
function EvaluationForm({
  tenantId,
  interview,
  card,
  changed,
}: {
  tenantId: string;
  interview: Interview;
  card: Scorecard;
  changed: () => void;
}) {
  const [key] = useState(() => crypto.randomUUID());
  const submit = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/interviews/${interview.id}/evaluations`, {
        requestKey: key,
        version: interview.version,
        ratings: Object.fromEntries(
          card.criteria.map((c) => [
            c.code,
            {
              value: Number(val(f, `rating:${c.code}`)),
              comment: val(f, `comment:${c.code}`),
            },
          ]),
        ),
        recommendation: val(f, "recommendation"),
        feedback: val(f, "feedback"),
      }),
    onSuccess: changed,
  });
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        submit.mutate(new FormData(e.currentTarget));
      }}
    >
      <h3>My interview scorecard</h3>
      <p>
        Scale: {card.minimum}–{card.maximum}.{" "}
        {card.weighted ? "Weighted" : "Unweighted"} average. Submission is
        immutable.
      </p>
      {card.criteria.map((c) => (
        <div className="form-grid" key={c.code}>
          <Field label={`${c.name} rating *`}>
            <input
              type="number"
              required
              name={`rating:${c.code}`}
              min={card.minimum}
              max={card.maximum}
              step="0.01"
            />
          </Field>
          <Field label={`${c.name} evidence${c.commentRequired ? " *" : ""}`}>
            <textarea
              name={`comment:${c.code}`}
              required={c.commentRequired}
              maxLength={2000}
            />
          </Field>
          <p>Weight: {c.weight}</p>
        </div>
      ))}
      <Select name="recommendation" label="Overall recommendation *">
        {card.recommendations.map((r) => (
          <option key={r}>{r}</option>
        ))}
      </Select>
      <Field
        label={`Overall feedback${card.overallCommentRequired ? " *" : ""}`}
      >
        <textarea
          name="feedback"
          required={card.overallCommentRequired}
          maxLength={4000}
        />
      </Field>
      {submit.error && <ErrorState error={submit.error} />}
      <button className="primary" disabled={submit.isPending}>
        Submit immutable scorecard
      </button>
    </form>
  );
}
