import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { EmptyState, ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { formatDate, useMasters } from "../people/api";
import type { PeopleProps } from "../people/types";
import {
  Text,
  Select,
  Pager,
  DefinitionOptions,
  endpoint,
  useDefinitions,
  val,
} from "./shared";
import type { Candidate, Application, Definition, Job, Page } from "./types";
import {
  CandidateSupport,
  CandidateMerge,
  ApplicationSupport,
} from "./CandidateSupport";
type Event = { action: string; reason: string; created_at: string };
export function Candidates({ tenantId, permissions }: PeopleProps) {
  const [historyPage, setHistoryPage] = useState(0);
  const [search, setSearch] = useState(""),
    [page, setPage] = useState(0),
    [editing, setEditing] = useState<Candidate | null | undefined>(),
    [selected, setSelected] = useState<Candidate>();
  const list = useQuery({
    queryKey: ["recruitment-candidates", tenantId, search, page],
    queryFn: () =>
      api<Page<Candidate>>(
        `${endpoint(tenantId)}/candidates?search=${encodeURIComponent(search)}&page=${page}`,
      ),
  });
  const history = useQuery({
    staleTime: 0,
    queryKey: ["candidate-history", tenantId, selected?.id, historyPage],
    queryFn: () =>
      api<Page<Event>>(
        `${endpoint(tenantId)}/candidates/${selected!.id}/history-page?page=${historyPage}`,
      ),
    enabled: !!selected,
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">CANDIDATE MANAGEMENT</div>
          <h1>Candidates</h1>
          <p className="intro">
            Maintain one candidate identity with separate applications for each
            vacancy.
          </p>
        </div>
        {permissions.has("recruitment.candidate.manage") && (
          <button className="primary" onClick={() => setEditing(null)}>
            Register candidate
          </button>
        )}
      </div>
      {editing !== undefined && (
        <CandidateForm
          key={`${editing?.id ?? "new"}-${editing?.version ?? 0}`}
          tenantId={tenantId}
          permissions={permissions}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void list.refetch();
          }}
        />
      )}
      <Field label="Search candidates">
        <input
          value={search}
          onChange={(e) => {
            setSearch(e.target.value);
            setPage(0);
          }}
          placeholder="Name, code or email"
        />
      </Field>
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.items.length ? (
        <EmptyState title="No matching candidates">
          Registration creates a candidate, not an employee or a login account.
        </EmptyState>
      ) : (
        <section className="panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Candidate</th>
                  <th>Contact</th>
                  <th>Experience</th>
                  <th>Available joining</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {list.data.items.map((c) => (
                  <tr key={c.id}>
                    <td>
                      {c.firstName} {c.lastName}
                      <small>{c.code}</small>
                    </td>
                    <td>
                      {c.email}
                      <small>{c.phone}</small>
                    </td>
                    <td>{c.experienceMonths} months</td>
                    <td>{formatDate(c.availableJoiningDate)}</td>
                    <td>
                      <button
                        className="text-button"
                        onClick={() => {
                          setHistoryPage(0);
                          setSelected(c);
                        }}
                      >
                        Profile & history
                      </button>
                      {permissions.has("recruitment.candidate.manage") && (
                        <button
                          className="text-button"
                          onClick={() => setEditing(c)}
                        >
                          Edit profile
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </section>
      )}
      {selected && (
        <section className="panel">
          <div className="panel-heading">
            <h2>
              {selected.firstName} {selected.lastName}
            </h2>
            <button
              className="text-button"
              onClick={() => setSelected(undefined)}
            >
              Close profile
            </button>
          </div>
          <p>
            {selected.qualification} · {selected.experienceMonths} months total
            / {selected.relevantExperienceMonths} months relevant experience
          </p>
          <p>
            {selected.currentCompany} · {selected.currentDesignation}
          </p>
          <p>Skills: {selected.skills}</p>
          <p>
            Current location: {selected.currentLocation} · Preferred:{" "}
            {selected.preferredLocation}
          </p>
          <p>
            Notice: {selected.noticeDays} days · Available{" "}
            {formatDate(selected.availableJoiningDate)}
          </p>
          {selected.expectedSalary && (
            <p>
              Authorized expected salary:{" "}
              {selected.expectedSalary.amount.toFixed(2)}{" "}
              {selected.expectedSalary.currency}
            </p>
          )}
          <h3>Candidate activity</h3>
          <CandidateSupport
            tenantId={tenantId}
            permissions={permissions}
            candidate={selected}
            refresh={() => {
              void history.refetch();
            }}
          />
          {selected.status === "ACTIVE" &&
            permissions.has("recruitment.candidate.merge") && (
              <CandidateMerge
                tenantId={tenantId}
                primary={selected}
                done={(c) => {
                  setSelected(c);
                  void list.refetch();
                  void history.refetch();
                }}
              />
            )}
          {history.error && <ErrorState error={history.error} />}
          {history.data?.items.map((e, i) => (
            <p key={i}>
              <strong>{e.action.replaceAll("_", " ")}</strong> · {e.reason}
              <small>{new Date(e.created_at).toLocaleString()}</small>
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
      )}
    </>
  );
}
function CandidateForm({
  tenantId,
  permissions,
  prior,
  done,
}: PeopleProps & { prior: Candidate | null; done: () => void }) {
  const masters = useMasters(tenantId);
  const [entity, setEntity] = useState(prior?.legalEntityId ?? ""),
    [key] = useState(() => crypto.randomUUID());
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/candidates${prior ? `/${prior.id}` : ""}`,
        {
          requestKey: key,
          code: val(f, "code"),
          legalEntityId: entity,
          branchId: val(f, "branch"),
          firstName: val(f, "first"),
          lastName: val(f, "last"),
          email: val(f, "email"),
          phone: val(f, "phone") || null,
          currentLocation: val(f, "location"),
          preferredLocation: val(f, "preferred"),
          currentCompany: val(f, "company"),
          currentDesignation: val(f, "designation"),
          experienceMonths: Number(val(f, "experience")),
          relevantExperienceMonths: Number(val(f, "relevant")),
          qualification: val(f, "qualification"),
          skills: val(f, "skills"),
          noticeDays: Number(val(f, "notice")),
          availableJoiningDate: val(f, "joining"),
          expectedSalary: val(f, "salary")
            ? { amount: val(f, "salary"), currency: val(f, "currency") }
            : null,
          version: prior?.version ?? 0,
        },
        prior ? "PATCH" : "POST",
      ),
    onSuccess: done,
  });
  if (masters.isPending)
    return (
      <section className="panel">
        <Loading>Loading organization options…</Loading>
        <button className="secondary" onClick={done}>
          Cancel
        </button>
      </section>
    );
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(new FormData(e.currentTarget));
      }}
    >
      <h2>{prior ? "Edit candidate" : "Candidate registration"}</h2>
      <h3>Identity and contact</h3>
      <div className="form-grid">
        <Text
          name="code"
          label="Candidate code *"
          initial={prior?.code}
          readOnly={!!prior}
        />
        <Text name="first" label="First name *" initial={prior?.firstName} />
        <Text name="last" label="Last name *" initial={prior?.lastName} />
        <Text
          name="email"
          label="Email *"
          type="email"
          initial={prior?.email}
        />
        <Text
          name="phone"
          label="Phone"
          initial={prior?.phone}
          required={false}
        />
        <Field label="Origin legal entity *">
          <select
            required
            value={entity}
            onChange={(e) => setEntity(e.target.value)}
            disabled={!!prior}
          >
            <option value="">Choose legal entity</option>
            {masters.data?.["legal-entities"].map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </Field>
        <Select name="branch" label="Origin branch *" initial={prior?.branchId}>
          {masters.data?.branches
            .filter(
              (m) =>
                m.details.legal_entity_id === entity &&
                (!prior || m.id === prior.branchId),
            )
            .map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
        </Select>
        <Text
          name="location"
          label="Current location"
          initial={prior?.currentLocation}
          required={false}
        />
        <Text
          name="preferred"
          label="Preferred location"
          initial={prior?.preferredLocation}
          required={false}
        />
      </div>
      <h3>Professional information</h3>
      <div className="form-grid">
        <Text
          name="company"
          label="Current company"
          initial={prior?.currentCompany}
          required={false}
        />
        <Text
          name="designation"
          label="Current designation"
          initial={prior?.currentDesignation}
          required={false}
        />
        <Text
          name="experience"
          label="Total experience (months) *"
          type="number"
          initial={prior?.experienceMonths ?? 0}
        />
        <Text
          name="relevant"
          label="Relevant experience (months) *"
          type="number"
          initial={prior?.relevantExperienceMonths ?? 0}
        />
        <Text
          name="qualification"
          label="Highest qualification *"
          initial={prior?.qualification}
        />
        <Text
          name="skills"
          label="Skills"
          initial={prior?.skills}
          required={false}
        />
        <Text
          name="notice"
          label="Notice period (days) *"
          type="number"
          initial={prior?.noticeDays ?? 0}
        />
        <Text
          name="joining"
          label="Available joining date *"
          type="date"
          initial={prior?.availableJoiningDate}
        />
      </div>
      {permissions.has("recruitment.compensation.manage") &&
        permissions.has("recruitment.compensation.view") && (
          <>
            <h3>Confidential compensation expectation</h3>
            <div className="form-grid">
              <Text
                name="salary"
                label="Expected amount"
                type="number"
                initial={prior?.expectedSalary?.amount}
                required={false}
              />
              <Text
                name="currency"
                label="Currency"
                initial={prior?.expectedSalary?.currency ?? "INR"}
                required={false}
              />
            </div>
          </>
        )}
      <p className="form-hint">
        Email and normalized phone duplicates are blocked. After saving, open
        the candidate profile to manage private resumes, review duplicates and
        track authorized communications.
      </p>
      {masters.error && <ErrorState error={masters.error} />}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Save candidate
        </button>
        <button className="secondary" type="button" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
export function Applications({ tenantId, permissions }: PeopleProps) {
  const [historyPage, setHistoryPage] = useState(0);
  const [page, setPage] = useState(0),
    [jobFilter, setJobFilter] = useState(""),
    [stageFilter, setStageFilter] = useState(""),
    [creating, setCreating] = useState(false),
    [board, setBoard] = useState(false),
    [selected, setSelected] = useState<Application>();
  const jobs = useQuery({
    queryKey: ["recruitment-job-options", tenantId],
    queryFn: () =>
      api<Page<Job>>(`${endpoint(tenantId)}/job-openings?size=100`),
  });
  const list = useQuery({
    queryKey: [
      "recruitment-applications",
      tenantId,
      page,
      jobFilter,
      stageFilter,
    ],
    queryFn: () =>
      api<Page<Application>>(
        `${endpoint(tenantId)}/applications?page=${page}${jobFilter ? `&jobId=${jobFilter}` : ""}${stageFilter ? `&stage=${encodeURIComponent(stageFilter)}` : ""}`,
      ),
  });
  const detail = useQuery({
    queryKey: ["recruitment-application", tenantId, selected?.id],
    queryFn: () =>
      api<{ application: Application; pipeline: Definition }>(
        `${endpoint(tenantId)}/applications/${selected!.id}`,
      ),
    enabled: !!selected,
  });
  const history = useQuery({
    queryKey: [
      "recruitment-application-history",
      tenantId,
      selected?.id,
      historyPage,
    ],
    queryFn: () =>
      api<Page<Event>>(
        `${endpoint(tenantId)}/candidates/${selected!.candidateId}/history-page?applicationId=${selected!.id}&page=${historyPage}`,
      ),
    enabled: !!selected,
  });
  const move = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/applications/${selected!.id}/stage-transition`,
        {
          version: detail.data!.application.version,
          targetStage: val(f, "target"),
          reason: val(f, "reason"),
        },
      ),
    onSuccess: () => {
      void list.refetch();
      void detail.refetch();
      void history.refetch();
    },
  });
  const pipeline = detail.data?.pipeline.configuration.pipeline,
    current = pipeline?.stages.find(
      (s) => s.code === detail.data?.application.stageCode,
    );
  const allowed =
    pipeline?.stages.filter(
      (s) =>
        current?.allowedNext.includes(s.code) &&
        ["STANDARD", "HOLD", "REJECTED", "WITHDRAWN"].includes(s.kind),
    ) ?? [];
  const groups = new Map<string, Application[]>();
  list.data?.items.forEach((a) => {
    const key = `${a.pipelineVersionId}:${a.stageCode}`;
    groups.set(key, [...(groups.get(key) ?? []), a]);
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">APPLICANT TRACKING</div>
          <h1>Recruitment pipeline</h1>
          <p className="intro">
            Applications keep their original pipeline version and complete stage
            history.
          </p>
        </div>
        {permissions.has("recruitment.candidate.manage") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Add application
          </button>
        )}
      </div>
      {creating && (
        <ApplicationForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void list.refetch();
          }}
        />
      )}
      <div className="form-grid">
        <Field label="Filter by job">
          <select
            value={jobFilter}
            onChange={(e) => {
              setJobFilter(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All visible jobs</option>
            {jobs.data?.items.map((j) => (
              <option key={j.id} value={j.id}>
                {j.title} · {j.code}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Stage code filter">
          <input
            value={stageFilter}
            onChange={(e) => {
              setStageFilter(e.target.value.toUpperCase());
              setPage(0);
            }}
          />
        </Field>
      </div>
      <div className="button-row">
        <button
          className={!board ? "primary" : "secondary"}
          onClick={() => setBoard(false)}
        >
          List view
        </button>
        <button
          className={board ? "primary" : "secondary"}
          onClick={() => setBoard(true)}
        >
          Board view
        </button>
      </div>
      {jobs.error && <ErrorState error={jobs.error} />}
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : !list.data.items.length ? (
        <EmptyState title="No matching applications">
          Choose an active candidate, open vacancy and configured recruitment
          source.
        </EmptyState>
      ) : (
        <section className="panel">
          {board ? (
            <>
              <p className="form-hint">
                Board shows the current page; columns retain separate pipeline
                versions.
              </p>
              <div className="recruitment-board">
                {[...groups].map(([key, applications]) => (
                  <section className="recruitment-column" key={key}>
                    <h3>
                      {applications[0].stageName} · {applications.length}
                    </h3>
                    {applications.map((a) => (
                      <div className="recruitment-card" key={a.id}>
                        <strong>{a.candidateName}</strong>
                        <p>{a.jobTitle}</p>
                        <button
                          className="text-button"
                          onClick={() => {
                            setHistoryPage(0);
                            setSelected(a);
                          }}
                        >
                          Review application
                        </button>
                      </div>
                    ))}
                  </section>
                ))}
              </div>
            </>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>Candidate</th>
                    <th>Job</th>
                    <th>Stage</th>
                    <th>Applied</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {list.data.items.map((a) => (
                    <tr key={a.id}>
                      <td>
                        {a.candidateName}
                        <small>{a.candidateCode}</small>
                      </td>
                      <td>{a.jobTitle}</td>
                      <td>
                        {a.stageName}
                        <small>{a.stageKind}</small>
                      </td>
                      <td>{new Date(a.createdAt).toLocaleDateString()}</td>
                      <td>
                        <button
                          className="text-button"
                          onClick={() => {
                            setHistoryPage(0);
                            setSelected(a);
                          }}
                        >
                          Review application
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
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
        <section className="panel">
          <div className="panel-heading">
            <h2>
              {selected.candidateName} · {selected.jobTitle}
            </h2>
            <button
              className="text-button"
              onClick={() => setSelected(undefined)}
            >
              Close application
            </button>
          </div>
          {detail.isPending ? (
            <Loading />
          ) : detail.error ? (
            <ErrorState error={detail.error} />
          ) : (
            detail.data && (
              <>
                <p>
                  Current stage:{" "}
                  <strong>{detail.data.application.stageName}</strong> ·{" "}
                  {detail.data.pipeline.name} v{detail.data.pipeline.version}
                </p>
                <p>{detail.data.application.remarks}</p>
                <ApplicationSupport
                  tenantId={tenantId}
                  permissions={permissions}
                  application={detail.data.application}
                  refresh={() => {
                    void detail.refetch();
                    void list.refetch();
                    void history.refetch();
                  }}
                />
                {permissions.has("recruitment.candidate.manage") &&
                  ["STANDARD", "HOLD"].includes(
                    detail.data.application.stageKind,
                  ) &&
                  allowed.length > 0 && (
                    <form
                      onSubmit={(e) => {
                        e.preventDefault();
                        move.mutate(new FormData(e.currentTarget));
                      }}
                    >
                      <Select name="target" label="Next stage *">
                        {allowed.map((s) => (
                          <option key={s.code} value={s.code}>
                            {s.name}
                          </option>
                        ))}
                      </Select>
                      <Text name="reason" label="Transition reason *" />
                      {move.error && <ErrorState error={move.error} />}
                      <button className="primary" disabled={move.isPending}>
                        Move application
                      </button>
                    </form>
                  )}
              </>
            )
          )}
          <h3>Stage history</h3>
          {history.error && <ErrorState error={history.error} />}
          {history.data?.items.map((e, i) => (
            <p key={i}>
              <strong>{e.action.replaceAll("_", " ")}</strong> · {e.reason}
              <small>{new Date(e.created_at).toLocaleString()}</small>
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
      )}
    </>
  );
}
function ApplicationForm({
  tenantId,
  done,
}: {
  tenantId: string;
  done: () => void;
}) {
  const definitions = useDefinitions(tenantId),
    [search, setSearch] = useState(""),
    [key] = useState(() => crypto.randomUUID());
  const candidates = useQuery({
    queryKey: ["application-candidate-options", tenantId, search],
    queryFn: () =>
      api<Page<Candidate>>(
        `${endpoint(tenantId)}/candidates?size=100&search=${encodeURIComponent(search)}`,
      ),
  });
  const jobs = useQuery({
    queryKey: ["recruitment-job-options", tenantId],
    queryFn: () =>
      api<Page<Job>>(`${endpoint(tenantId)}/job-openings?size=100`),
  });
  const save = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/applications`, {
        requestKey: key,
        candidateId: val(f, "candidate"),
        jobId: val(f, "job"),
        sourceVersionId: val(f, "source"),
        remarks: val(f, "remarks"),
      }),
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
      <h2>New candidate application</h2>
      <div className="form-grid">
        <Field label="Find candidate">
          <input value={search} onChange={(e) => setSearch(e.target.value)} />
        </Field>
        <Select name="candidate" label="Candidate *">
          {candidates.data?.items
            .filter((c) => c.status === "ACTIVE")
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.firstName} {c.lastName} · {c.code}
              </option>
            ))}
        </Select>
        <Select name="job" label="Open vacancy *">
          {jobs.data?.items
            .filter((j) => j.status === "OPEN")
            .map((j) => (
              <option key={j.id} value={j.id}>
                {j.title} · {j.code}
              </option>
            ))}
        </Select>
        <Select name="source" label="Recruitment source *">
          <DefinitionOptions definitions={definitions.data} kind="SOURCE" />
        </Select>
        <Text name="remarks" label="Application remarks" required={false} />
      </div>
      {candidates.data && candidates.data.total > 100 && (
        <p>Narrow the candidate search to see further matches.</p>
      )}
      {[candidates.error, jobs.error, definitions.error, save.error].map(
        (error, i) => error && <ErrorState key={i} error={error} />,
      )}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          Create application
        </button>
        <button className="secondary" type="button" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
