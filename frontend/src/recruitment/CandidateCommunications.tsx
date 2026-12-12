import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base } from "../people/api";
import { Text, Select, Pager, endpoint, val } from "./shared";
import type { Candidate, Application, Page } from "./types";
type Template = {
  id: string;
  code: string;
  name: string;
  version: number;
  kind: string;
  subject: string;
  body: string;
};
type Mail = {
  id: string;
  recipient: string;
  subject: string;
  body: string;
  status: string;
  version: number;
  last_error: string | null;
  created_at: string;
  candidate_id: string;
};
export function EmailTemplateConfiguration({ tenantId }: { tenantId: string }) {
  const list = useQuery({
    queryKey: ["email-templates", tenantId],
    queryFn: () =>
      api<Template[]>(`${base(tenantId)}/notifications/email-templates`),
  });
  const [editing, setEditing] = useState<Template | null | undefined>();
  const publish = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(`${base(tenantId)}/notifications/email-templates`, {
        code: val(f, "code"),
        name: val(f, "name"),
        kind: val(f, "kind"),
        subject: val(f, "subject"),
        body: val(f, "body"),
        expectedVersion: editing?.version ?? 0,
      }),
    onSuccess: () => {
      setEditing(undefined);
      void list.refetch();
    },
  });
  return (
    <section className="panel">
      <div className="panel-heading">
        <h2>Candidate email templates</h2>
        <button className="secondary" onClick={() => setEditing(null)}>
          New email template
        </button>
      </div>
      <p>
        Templates publish immutable versions. Plain text placeholders:{" "}
        {"{{candidateName}}, {{candidateCode}}, {{jobTitle}}"}. Interview/offer
        templates are reserved for verified domain actions.
      </p>
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : (
        <ul>
          {list.data.map((t) => (
            <li key={t.id}>
              {t.name} · {t.code} v{t.version} · {t.kind}{" "}
              {!list.data.some(
                (other) => other.code === t.code && other.version > t.version,
              ) && (
                <button className="text-button" onClick={() => setEditing(t)}>
                  Revise email template
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {editing !== undefined && (
        <form
          key={editing?.id ?? "new"}
          onSubmit={(e) => {
            e.preventDefault();
            publish.mutate(new FormData(e.currentTarget));
          }}
        >
          <div className="form-grid">
            <Text
              name="code"
              label="Template code *"
              initial={editing?.code}
              readOnly={!!editing}
            />
            <Text
              name="name"
              label="Email template name *"
              initial={editing?.name}
            />
            <Select
              name="kind"
              label="Message type *"
              initial={editing?.kind ?? "GENERAL"}
            >
              {(editing
                ? [editing.kind]
                : ["GENERAL", "INTERVIEW", "OFFER"]
              ).map((k) => (
                <option key={k}>{k}</option>
              ))}
            </Select>
            <Text
              name="subject"
              label="Email subject *"
              initial={editing?.subject}
            />
          </div>
          <Field label="Email body *">
            <textarea
              name="body"
              required
              maxLength={10000}
              defaultValue={editing?.body}
            />
          </Field>
          {publish.error && <ErrorState error={publish.error} />}
          <div className="button-row">
            <button className="primary" disabled={publish.isPending}>
              Publish email template
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setEditing(undefined)}
            >
              Cancel
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
export function CandidateCommunications({
  tenantId,
  permissions,
  candidate,
  application,
}: {
  tenantId: string;
  permissions: Set<string>;
  candidate: Candidate;
  application?: Application;
}) {
  const [page, setPage] = useState(0),
    [key, setKey] = useState(() => crypto.randomUUID()),
    [selected, setSelected] = useState<Mail>();
  const list = useQuery({
    queryKey: ["candidate-communications", tenantId, candidate.id, page],
    queryFn: () =>
      api<Page<Mail>>(
        `${endpoint(tenantId)}/candidates/${candidate.id}/communications?page=${page}`,
      ),
  });
  const templates = useQuery({
    queryKey: ["email-templates", tenantId],
    queryFn: () =>
      api<Template[]>(`${base(tenantId)}/notifications/email-templates`),
  });
  const apps = useQuery({
    queryKey: ["communication-applications", tenantId, candidate.id],
    queryFn: () =>
      api<Page<Application>>(
        `${endpoint(tenantId)}/applications?candidateId=${candidate.id}&size=100`,
      ),
    enabled: !application,
  });
  const history = useQuery({
    queryKey: ["email-history", tenantId, selected?.id, selected?.version],
    queryFn: () =>
      api<{ action: string; detail: string; created_at: string }[]>(
        `${base(tenantId)}/notifications/emails/${selected!.id}/history`,
      ),
    enabled: !!selected,
  });
  const queue = useMutation({
    mutationFn: (f: FormData) =>
      writeApi(
        `${endpoint(tenantId)}/candidates/${candidate.id}/communications`,
        {
          requestKey: key,
          templateId: val(f, "template"),
          applicationId: application?.id ?? (val(f, "application") || null),
        },
      ),
    onSuccess: () => {
      setKey(crypto.randomUUID());
      void list.refetch();
    },
  });
  const command = useMutation({
    mutationFn: (f: FormData) =>
      writeApi<Mail>(
        `${base(tenantId)}/notifications/emails/${selected!.id}/${val(f, "action")}`,
        { version: selected!.version, reason: val(f, "reason") },
      ),
    onSuccess: (m) => {
      setSelected(m);
      void list.refetch();
      void history.refetch();
    },
  });
  return (
    <section className="panel">
      <h3>Candidate communications</h3>
      <p>
        Queued messages have not been sent. SMTP accepted means the mail server
        accepted the message; inbox delivery is unconfirmed. Uncertain outcomes
        require investigation and cannot be blindly retried.
      </p>
      {list.isPending ? (
        <Loading />
      ) : list.error ? (
        <ErrorState error={list.error} />
      ) : (
        <>
          <ul>
            {list.data.items.map((m) => (
              <li key={m.id}>
                <Status value={m.status} /> · {m.subject} · {m.recipient} ·{" "}
                {new Date(m.created_at).toLocaleString()}{" "}
                <button className="text-button" onClick={() => setSelected(m)}>
                  Review message
                </button>
              </li>
            ))}
          </ul>
          <Pager
            page={page}
            size={25}
            total={list.data.total}
            change={setPage}
          />
        </>
      )}
      {candidate.status === "ACTIVE" &&
        permissions.has("recruitment.communication.send") &&
        permissions.has("recruitment.candidate.manage") && (
          <form
            key={key}
            onSubmit={(e) => {
              e.preventDefault();
              queue.mutate(new FormData(e.currentTarget));
            }}
          >
            <h4>Prepare candidate email</h4>
            <p>Recipient snapshot: {candidate.email}</p>
            <Select name="template" label="Email template *">
              {templates.data
                ?.filter((t) => t.kind === "GENERAL")
                .map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name} v{t.version}
                  </option>
                ))}
            </Select>
            {!application && (
              <Select name="application" label="Job context" required={false}>
                {apps.data?.items
                  .filter((a) => a.candidateId === candidate.id)
                  .map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.jobTitle} · {a.stageName}
                    </option>
                  ))}
              </Select>
            )}
            {templates.error && <ErrorState error={templates.error} />}{" "}
            {apps.error && <ErrorState error={apps.error} />}{" "}
            {queue.error && <ErrorState error={queue.error} />}
            <button
              className="secondary"
              disabled={queue.isPending || templates.isPending}
            >
              Prepare message snapshot
            </button>
            {queue.isSuccess && (
              <p role="status">Message queued for review and dispatch.</p>
            )}
          </form>
        )}
      {selected && (
        <section className="panel">
          <div className="panel-heading">
            <h4>{selected.subject}</h4>
            <button
              className="text-button"
              onClick={() => setSelected(undefined)}
            >
              Close message
            </button>
          </div>
          <p>
            To: {selected.recipient} · <Status value={selected.status} />
          </p>
          <p style={{ whiteSpace: "pre-wrap" }}>{selected.body}</p>
          {selected.last_error && (
            <p>Delivery issue: {selected.last_error.replaceAll("_", " ")}</p>
          )}
          {permissions.has("recruitment.communication.send") &&
            permissions.has("recruitment.candidate.manage") &&
            ["QUEUED", "FAILED", "SENDING"].includes(selected.status) && (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  command.mutate(new FormData(e.currentTarget));
                }}
              >
                <Select name="action" label="Message action *">
                  {selected.status !== "SENDING" && (
                    <option value="dispatch">
                      Dispatch email to this recipient
                    </option>
                  )}
                  <option value="cancel-or-recover">
                    {selected.status === "SENDING"
                      ? "Recover old send as uncertain (after 10 minutes)"
                      : "Cancel unsent message"}
                  </option>
                </Select>
                <Text name="reason" label="Message action reason *" />
                {command.error && <ErrorState error={command.error} />}
                <button className="primary" disabled={command.isPending}>
                  Apply message action
                </button>
              </form>
            )}
          {history.error && <ErrorState error={history.error} />}
          <ul>
            {history.data?.map((h, i) => (
              <li key={i}>
                {h.action} · {h.detail} ·{" "}
                {new Date(h.created_at).toLocaleString()}
              </li>
            ))}
          </ul>
        </section>
      )}
    </section>
  );
}
