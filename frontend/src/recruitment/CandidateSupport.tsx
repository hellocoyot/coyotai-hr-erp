import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import { Text, Select, endpoint, val } from "./shared";
import type { Application, Candidate, Page } from "./types";
import { CandidateCommunications } from "./CandidateCommunications";
type DocumentVersion = {
  id: string;
  candidate_id: string;
  kind: string;
  version: number;
  filename: string;
  created_at: string;
  attached: boolean;
};
export function CandidateSupport({
  tenantId,
  permissions,
  candidate,
  application,
  refresh,
}: {
  tenantId: string;
  permissions: Set<string>;
  candidate: Candidate;
  application?: Application;
  refresh: () => void;
}) {
  const [uploadKey, setUploadKey] = useState(() => crypto.randomUUID());
  const [noteKey, setNoteKey] = useState(() => crypto.randomUUID());
  const docs = useQuery({
    queryKey: ["candidate-documents", tenantId, candidate.id, application?.id],
    queryFn: () =>
      api<DocumentVersion[]>(
        `${endpoint(tenantId)}/candidates/${candidate.id}/documents${application ? `?applicationId=${application.id}` : ""}`,
      ),
    enabled: permissions.has("recruitment.document.view"),
  });
  const upload = useMutation({
    mutationFn: async (f: FormData) => {
      const file = f.get("file");
      if (!(file instanceof File) || !file.size || file.size > 2097152)
        throw new Error("Choose a nonempty PDF of at most two megabytes.");
      const base64 = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result).split(",")[1]);
        reader.onerror = () =>
          reject(new Error("Could not read the selected file."));
        reader.readAsDataURL(file);
      });
      return writeApi(
        `${endpoint(tenantId)}/candidates/${candidate.id}/documents`,
        {
          requestKey: uploadKey,
          kind: val(f, "kind"),
          filename: file.name,
          base64,
          reason: val(f, "reason"),
        },
      );
    },
    onSuccess: () => {
      setUploadKey(crypto.randomUUID());
      void docs.refetch();
      refresh();
    },
  });
  const attach = useMutation({
    mutationFn: (id: string) =>
      writeApi(
        `${endpoint(tenantId)}/applications/${application!.id}/documents`,
        { version: application!.version, documentVersionId: id },
      ),
    onSuccess: () => {
      void docs.refetch();
      refresh();
    },
  });
  const note = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${endpoint(tenantId)}/candidates/${candidate.id}/notes`, {
        requestKey: noteKey,
        text: val(f, "text"),
      }),
    onSuccess: () => {
      setNoteKey(crypto.randomUUID());
      refresh();
    },
  });
  return (
    <>
      {permissions.has("recruitment.communication.view") && (
        <CandidateCommunications
          tenantId={tenantId}
          permissions={permissions}
          candidate={candidate}
          application={application}
        />
      )}
      {permissions.has("recruitment.candidate.manage") &&
        candidate.status === "ACTIVE" &&
        !application && (
          <form
            className="panel"
            key={noteKey}
            onSubmit={(e) => {
              e.preventDefault();
              note.mutate(new FormData(e.currentTarget));
            }}
          >
            <h3>Candidate note</h3>
            <Field label="Note *">
              <textarea name="text" required maxLength={2000} />
            </Field>
            {note.error && <ErrorState error={note.error} />}
            <button className="primary" disabled={note.isPending}>
              Save note
            </button>
          </form>
        )}
      {permissions.has("recruitment.document.view") && (
        <section className="panel">
          <h3>Private candidate documents</h3>
          {docs.isPending ? (
            <Loading />
          ) : docs.error ? (
            <ErrorState error={docs.error} />
          ) : docs.data?.length ? (
            <ul>
              {docs.data.map((d) => (
                <li key={d.id}>
                  {d.kind} v{d.version} · {d.filename} ·{" "}
                  {new Date(d.created_at).toLocaleString()} ·{" "}
                  <a
                    href={`${endpoint(tenantId)}/candidates/${candidate.id}/documents/${d.id}/download`}
                  >
                    Download PDF
                  </a>
                  {application &&
                    d.kind === "RESUME" &&
                    d.candidate_id === application.candidateId &&
                    permissions.has("recruitment.document.manage") &&
                    permissions.has("recruitment.candidate.manage") &&
                    ["STANDARD", "HOLD"].includes(application.stageKind) &&
                    (d.attached ? (
                      <span> · Attached</span>
                    ) : (
                      <button
                        type="button"
                        className="text-button"
                        disabled={attach.isPending}
                        onClick={() => attach.mutate(d.id)}
                      >
                        Attach resume version
                      </button>
                    ))}
                </li>
              ))}
            </ul>
          ) : (
            <p>No documents uploaded.</p>
          )}
          {attach.error && <ErrorState error={attach.error} />}
        </section>
      )}
      {!application &&
        candidate.status === "ACTIVE" &&
        permissions.has("recruitment.document.manage") &&
        permissions.has("recruitment.document.view") &&
        permissions.has("recruitment.candidate.manage") && (
          <form
            className="panel"
            key={uploadKey}
            onSubmit={(e) => {
              e.preventDefault();
              upload.mutate(new FormData(e.currentTarget));
            }}
          >
            <h3>Upload private document version</h3>
            <Select name="kind" label="Document kind *">
              <option value="RESUME">Resume</option>
              <option value="ATTACHMENT">Supporting document</option>
            </Select>
            <Field label="PDF file *">
              <input
                type="file"
                name="file"
                accept="application/pdf,.pdf"
                required
              />
            </Field>
            <Text name="reason" label="Document version reason *" />
            <p>
              PDF only, up to 2 MB and 100 pages. Encrypted files, forms,
              embedded files, scripts and external actions are rejected. Each
              upload preserves earlier versions.
            </p>
            {upload.error && <ErrorState error={upload.error} />}
            <button className="primary" disabled={upload.isPending}>
              Upload document version
            </button>
            {upload.isSuccess && <p role="status">Document version saved.</p>}
          </form>
        )}
    </>
  );
}
const mergeFields = [
  "currentLocation",
  "preferredLocation",
  "qualification",
  "skills",
  "experience",
  "noticeDays",
  "availableJoiningDate",
] as const;
export function ApplicationSupport({
  tenantId,
  permissions,
  application,
  refresh,
}: {
  tenantId: string;
  permissions: Set<string>;
  application: Application;
  refresh: () => void;
}) {
  const candidate = useQuery({
    queryKey: [
      "application-candidate-profile",
      tenantId,
      application.candidateId,
    ],
    queryFn: () =>
      api<Candidate>(
        `${endpoint(tenantId)}/candidates/${application.candidateId}`,
      ),
    enabled: permissions.has("recruitment.document.view"),
  });
  const withdraw = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/applications/${application.id}/withdraw`,
        { version: application.version, reason: val(f, "reason") },
      ),
    onSuccess: refresh,
  });
  return (
    <>
      {candidate.error && <ErrorState error={candidate.error} />}{" "}
      {candidate.data && (
        <CandidateSupport
          tenantId={tenantId}
          permissions={permissions}
          candidate={candidate.data}
          application={application}
          refresh={refresh}
        />
      )}{" "}
      {permissions.has("recruitment.candidate.manage") &&
        ["STANDARD", "HOLD"].includes(application.stageKind) && (
          <form
            className="panel"
            onSubmit={(e) => {
              e.preventDefault();
              withdraw.mutate(new FormData(e.currentTarget));
            }}
          >
            <h3>Withdraw application</h3>
            <Text name="reason" label="Withdrawal reason *" />
            {withdraw.error && <ErrorState error={withdraw.error} />}
            <button className="secondary" disabled={withdraw.isPending}>
              Withdraw application
            </button>
          </form>
        )}
    </>
  );
}
export function CandidateMerge({
  tenantId,
  primary,
  done,
}: {
  tenantId: string;
  primary: Candidate;
  done: (c: Candidate) => void;
}) {
  const [search, setSearch] = useState("");
  const [secondary, setSecondary] = useState("");
  const candidates = useQuery({
    queryKey: ["merge-candidate-search", tenantId, search],
    queryFn: () =>
      api<Page<Candidate>>(
        `${endpoint(tenantId)}/candidates?search=${encodeURIComponent(search)}&size=100`,
      ),
  });
  const review = useQuery({
    queryKey: ["candidate-merge-review", tenantId, primary.id, secondary],
    queryFn: () =>
      api<{
        primary: Candidate;
        secondary: Candidate;
        primaryApplications: { id: string }[];
        secondaryApplications: { id: string }[];
      }>(
        `${endpoint(tenantId)}/candidates/${primary.id}/merge-review?secondaryId=${secondary}`,
      ),
    enabled: !!secondary,
  });
  const merge = useMutation({
    mutationFn: (f: FormData) =>
      writeApi<Candidate>(
        `${endpoint(tenantId)}/candidates/${primary.id}/merge`,
        {
          secondaryId: secondary,
          primaryVersion: review.data!.primary.version,
          secondaryVersion: review.data!.secondary.version,
          adoptFields: f.getAll("fields"),
          reason: val(f, "reason"),
        },
      ),
    onSuccess: (c) => {
      setSecondary("");
      done(c);
    },
  });
  return (
    <section className="panel">
      <h3>Review duplicate candidate</h3>
      <p>
        This candidate remains primary. Original records, contacts, compensation
        and all applications are preserved. Only selected professional details
        are copied. Merging requires tenant-wide authorization.
      </p>
      <Field label="Find duplicate candidate">
        <input
          value={search}
          onChange={(e) => {
            setSearch(e.target.value);
            setSecondary("");
          }}
        />
      </Field>
      <Field label="Secondary candidate">
        <select
          value={secondary}
          onChange={(e) => setSecondary(e.target.value)}
        >
          <option value="">Choose candidate to review</option>
          {candidates.data?.items
            .filter((c) => c.id !== primary.id && c.status === "ACTIVE")
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.code} · {c.firstName} {c.lastName} · {c.email}
              </option>
            ))}
        </select>
      </Field>
      {candidates.error && <ErrorState error={candidates.error} />}{" "}
      {review.isFetching && <Loading />}
      {review.error && <ErrorState error={review.error} />}{" "}
      {review.data && secondary && (
        <form
          key={secondary}
          onSubmit={(e) => {
            e.preventDefault();
            merge.mutate(new FormData(e.currentTarget));
          }}
        >
          <p>
            Keep {review.data.primary.code} (
            {review.data.primaryApplications.length} applications). Merge{" "}
            {review.data.secondary.code} (
            {review.data.secondaryApplications.length} applications).
          </p>
          <p>
            Primary contact: {review.data.primary.email} ·{" "}
            {review.data.primary.phone}; secondary contact:{" "}
            {review.data.secondary.email} · {review.data.secondary.phone}.
          </p>
          {mergeFields.map((field) => (
            <label className="field" key={field}>
              <input type="checkbox" name="fields" value={field} />
              <span>
                Use secondary {field}:{" "}
                {field === "experience"
                  ? `${review.data!.primary.experienceMonths}/${review.data!.primary.relevantExperienceMonths} → ${review.data!.secondary.experienceMonths}/${review.data!.secondary.relevantExperienceMonths} months`
                  : `${review.data!.primary[field]} → ${review.data!.secondary[field]}`}
              </span>
            </label>
          ))}
          <Text name="reason" label="Reviewed merge reason *" />
          {merge.error && <ErrorState error={merge.error} />}
          <button
            className="primary"
            disabled={merge.isPending || review.isFetching}
          >
            Confirm reviewed merge
          </button>
        </form>
      )}
    </section>
  );
}
