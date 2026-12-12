import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api, writeApi } from "../api";
import { ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import { Text, Select, Pager, endpoint, val } from "./shared";
import type {
  Selection,
  Application,
  Job,
  Definition,
  Candidate,
  Page,
} from "./types";
type Options = {
  application: Application;
  job: Job;
  designationName: string;
  candidate: Candidate;
  pipeline: Definition;
  routes: { version_id: string; name: string; version: number }[];
};
type Detail = {
  selection: Selection;
  interviews: {
    id: string;
    title: string;
    status: string;
    mandatory: boolean;
  }[];
  assessments: {
    id: string;
    status: string;
    outcome: string;
    mandatory: boolean;
  }[];
  interviewScores?: {
    interview_id: string;
    score: number;
    recommendation: string;
  }[];
  assessmentScores?: {
    assessment_id: string;
    total: number;
    passed: boolean;
  }[];
};
export function Selections({ tenantId, permissions }: PeopleProps) {
  const [page, setPage] = useState(0),
    [editing, setEditing] = useState<Selection | null | undefined>(),
    [selected, setSelected] = useState<Selection>();
  const list = useQuery({
    queryKey: ["candidate-selections", tenantId, page],
    staleTime: 0,
    queryFn: () =>
      api<Page<Selection>>(`${endpoint(tenantId)}/selections?page=${page}`),
  });
  const mayRecommend =
    permissions.has("recruitment.selection.manage") &&
    permissions.has("recruitment.compensation.manage") &&
    permissions.has("recruitment.compensation.view");
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">CANDIDATE SELECTION</div>
          <h1>Selection recommendations</h1>
          <p className="intro">
            Review required results and obtain independent approval before
            reserving an approved vacancy for an offer.
          </p>
        </div>
        {mayRecommend && (
          <button className="primary" onClick={() => setEditing(null)}>
            Recommend candidate
          </button>
        )}
      </div>
      {editing !== undefined && (
        <SelectionForm
          key={editing?.id ?? "new"}
          tenantId={tenantId}
          prior={editing}
          done={() => {
            setEditing(undefined);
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
                  <th>Joining</th>
                  <th>Compensation</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((s) => (
                  <tr key={s.id}>
                    <td>
                      {s.candidateName}
                      <small>
                        {s.candidateCode} · {s.jobTitle}
                      </small>
                    </td>
                    <td>{formatDate(s.proposedJoiningDate)}</td>
                    <td>
                      {s.compensation
                        ? `${s.compensation.monthlyAmount.toFixed(2)} ${s.compensation.currency}/month`
                        : "Restricted"}
                    </td>
                    <td>
                      <Status value={s.status} />
                    </td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => setSelected(s)}
                      >
                        Selection review & history
                      </button>
                      {s.status === "DRAFT" && mayRecommend && (
                        <button
                          className="text-button"
                          onClick={() => setEditing(s)}
                        >
                          Edit recommendation draft
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!list.data.items.length && (
            <p>No selection recommendations in your authorized scope.</p>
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
        <SelectionDetail
          key={selected.id}
          tenantId={tenantId}
          permissions={permissions}
          selected={selected}
          close={() => setSelected(undefined)}
          changed={() => {
            setSelected(undefined);
            void list.refetch();
          }}
        />
      )}
    </>
  );
}
function SelectionForm({
  tenantId,
  prior,
  done,
}: {
  tenantId: string;
  prior: Selection | null;
  done: () => void;
}) {
  const [app, setApp] = useState(prior?.applicationId ?? ""),
    [key] = useState(() => crypto.randomUUID());
  const applications = useQuery({
    queryKey: ["selection-application-options", tenantId],
    queryFn: () =>
      api<Page<Application>>(`${endpoint(tenantId)}/applications?size=100`),
  });
  const options = useQuery({
    queryKey: ["selection-options", tenantId, app],
    queryFn: () =>
      api<Options>(
        `${endpoint(tenantId)}/selections/application-options/${app}`,
      ),
    enabled: !!app,
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/selections${prior ? `/${prior.id}` : ""}`,
        {
          requestKey: key,
          applicationId: app,
          proposedDesignationId: options.data!.job.designationId,
          proposedJoiningDate: val(f, "joining"),
          targetStage: val(f, "target"),
          routeVersionId: val(f, "route"),
          compensation: {
            monthlyAmount: Number(val(f, "amount")),
            currency: val(f, "currency"),
          },
          reason: val(f, "reason"),
          version: prior?.version ?? 0,
        },
        prior ? "PATCH" : "POST",
      ),
    onSuccess: done,
  });
  const d = options.data,
    current = d?.pipeline.configuration.pipeline?.stages.find(
      (s) => s.code === d.application.stageCode,
    ),
    targets = d?.pipeline.configuration.pipeline?.stages.filter(
      (s) => s.kind === "SELECTED" && current?.allowedNext.includes(s.code),
    );
  return (
    <form
      className="panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>
        {prior
          ? "Edit selection recommendation"
          : "Recommend candidate for approval"}
      </h2>
      <Field label="Selection application *">
        <select
          required
          disabled={!!prior}
          value={app}
          onChange={(e) => setApp(e.target.value)}
        >
          <option value="">Choose screened application</option>
          {applications.data?.items
            .filter(
              (a) =>
                a.id === prior?.applicationId ||
                ["STANDARD", "HOLD"].includes(a.stageKind),
            )
            .map((a) => (
              <option key={a.id} value={a.id}>
                {a.candidateCode} · {a.candidateName} · {a.jobTitle}
              </option>
            ))}
        </select>
      </Field>
      {applications.isPending && <Loading />}{" "}
      {applications.error && <ErrorState error={applications.error} />}{" "}
      {app && options.isPending && <Loading />}{" "}
      {options.error && <ErrorState error={options.error} />}{" "}
      {d && (
        <div key={app}>
          <p>
            Candidate: {d.candidate.firstName} {d.candidate.lastName} ·{" "}
            {d.candidate.code}. Approved designation: {d.designationName}.
            Unreserved positions:{" "}
            {d.job.positions - d.job.filledPositions - d.job.reservedPositions}.
          </p>
          <p>
            All required interviews and assessments must be complete. The
            designation and compensation budget follow approved manpower.
          </p>
          <div className="form-grid">
            <Text
              name="joining"
              label="Proposed joining date *"
              type="date"
              initial={
                prior?.proposedJoiningDate ?? d.candidate.availableJoiningDate
              }
            />
            <Select
              name="target"
              label="Selected pipeline stage *"
              initial={prior?.targetStage}
            >
              {targets?.map((s) => (
                <option key={s.code} value={s.code}>
                  {s.name}
                </option>
              ))}
            </Select>
            <Select
              name="route"
              label="Selection approval route *"
              initial={prior?.routeVersionId}
            >
              {d.routes.map((r) => (
                <option key={r.version_id} value={r.version_id}>
                  {r.name} v{r.version}
                </option>
              ))}
            </Select>
            <Text
              name="amount"
              label="Proposed monthly compensation *"
              type="number"
              initial={
                prior?.compensation?.monthlyAmount ??
                d.candidate.expectedSalary?.amount
              }
            />
            <Text
              name="currency"
              label="Compensation currency *"
              initial={
                prior?.compensation?.currency ??
                d.candidate.expectedSalary?.currency ??
                "INR"
              }
            />
          </div>
          <Text
            name="reason"
            label="Selection recommendation reason *"
            initial={prior?.reason}
          />
          {!targets?.length && (
            <p>
              There is no allowed SELECTED transition from this application's
              current stage. Review the configured pipeline and complete the
              preceding stage first.
            </p>
          )}
        </div>
      )}
      <p>Application lookup includes the latest 100 visible records.</p>
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button
          className="primary"
          disabled={save.isPending || !d || !targets?.length}
        >
          Save selection draft
        </button>
        <button className="secondary" type="button" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
function SelectionDetail({
  tenantId,
  permissions,
  selected,
  close,
  changed,
}: PeopleProps & {
  selected: Selection;
  close: () => void;
  changed: () => void;
}) {
  const [page, setPage] = useState(0);
  const detail = useQuery({
    queryKey: ["selection-detail", tenantId, selected.id, selected.version],
    queryFn: () =>
      api<Detail>(`${endpoint(tenantId)}/selections/${selected.id}`),
    refetchOnMount: "always",
  });
  const history = useQuery({
    queryKey: [
      "selection-history",
      tenantId,
      selected.id,
      detail.data?.selection.version,
      page,
    ],
    queryFn: () =>
      api<Page<{ action: string; reason: string; created_at: string }>>(
        `${endpoint(tenantId)}/selections/${selected.id}/history?page=${page}`,
      ),
  });
  const command = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/selections/${selected.id}/${val(f, "action")}`,
        { version: detail.data!.selection.version, reason: val(f, "reason") },
      ),
    onSuccess: changed,
  });
  if (detail.isPending) return <Loading />;
  if (detail.error) return <ErrorState error={detail.error} />;
  const d = detail.data,
    s = d.selection;
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>
          {s.candidateName} · {s.jobTitle}
        </h2>
        <button className="text-button" onClick={close}>
          Close selection
        </button>
      </div>
      <p>
        <Status value={s.status} /> · Proposed joining{" "}
        {formatDate(s.proposedJoiningDate)}
      </p>
      <p>{s.reason}</p>
      {s.compensation && (
        <p>
          Authorized monthly compensation:{" "}
          {s.compensation.monthlyAmount.toFixed(2)} {s.compensation.currency}
        </p>
      )}
      <h3>Interview summary</h3>
      <ul>
        {d.interviews.map((i) => (
          <li key={i.id}>
            {i.title} · {i.status} · {i.mandatory ? "Required" : "Optional"}
            {d.interviewScores
              ?.filter((score) => score.interview_id === i.id)
              .map((score, n) => (
                <span key={n}>
                  {" "}
                  · Score {score.score}, {score.recommendation}
                </span>
              ))}
          </li>
        ))}
      </ul>
      {permissions.has("recruitment.evaluation.view") && (
        <Link to="/recruitment/interviews">
          Review authorized interview scorecards
        </Link>
      )}
      <h3>Assessment summary</h3>
      <ul>
        {d.assessments.map((a) => (
          <li key={a.id}>
            {a.outcome} · {a.status} · {a.mandatory ? "Required" : "Optional"}
            {d.assessmentScores
              ?.filter((score) => score.assessment_id === a.id)
              .map((score, n) => (
                <span key={n}> · Total marks {score.total}</span>
              ))}
          </li>
        ))}
      </ul>
      {permissions.has("recruitment.assessment.view") && (
        <Link to="/recruitment/assessments">
          Review authorized assessment results
        </Link>
      )}{" "}
      {s.workflowId && (
        <p>
          <Link to="/approvals">View shared approval inbox</Link>
        </p>
      )}
      {permissions.has("recruitment.selection.manage") &&
        ["DRAFT", "PENDING_APPROVAL", "APPROVED"].includes(s.status) && (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              command.mutate(new FormData(e.currentTarget));
            }}
          >
            <Select name="action" label="Selection action *">
              {s.status === "DRAFT" &&
                permissions.has("recruitment.compensation.manage") &&
                permissions.has("recruitment.compensation.view") && (
                  <option value="submit">Submit independent approval</option>
                )}
              {(s.status !== "APPROVED" ||
                permissions.has("recruitment.selection.approve")) && (
                <option value="withdraw">Withdraw recommendation</option>
              )}
            </Select>
            <Text name="reason" label="Selection action reason *" />
            <p>
              Approval reserves capacity atomically. An approved selection with
              a started offer cannot be withdrawn here.
            </p>
            {command.error && <ErrorState error={command.error} />}
            <button className="primary" disabled={command.isPending}>
              Apply selection action
            </button>
          </form>
        )}
      <h3>Selection activity</h3>
      {history.error && <ErrorState error={history.error} />}{" "}
      {history.data?.items.map((h, i) => (
        <p key={i}>
          {h.action} · {h.reason}
          <small>{new Date(h.created_at).toLocaleString()}</small>
        </p>
      ))}
      {history.data && (
        <Pager
          page={page}
          size={25}
          total={history.data.total}
          change={setPage}
        />
      )}
    </section>
  );
}
