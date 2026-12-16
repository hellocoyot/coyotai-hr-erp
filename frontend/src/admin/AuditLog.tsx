import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "../api";
import { EmptyState, ErrorState, Loading } from "../components";
import { Field } from "../people/EmployeeForms";
import type { PeopleProps } from "../people/types";
import { formatMoment, sentence } from "./shared";
import "./admin.css";

type Page = {
  items: {
    id: string;
    occurredAt: string;
    actor: string | null;
    action: string;
    targetId: string;
    correlationId: string;
    details: string | null;
  }[];
  total: number;
  page: number;
  size: number;
  actions: string[];
  actors: { id: string; name: string }[];
  dateFormat: string;
  timeZone: string;
};

export function AuditLog({ tenantId }: PeopleProps) {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [action, setAction] = useState("");
  const [actorId, setActorId] = useState("");
  const [page, setPage] = useState(0);
  const query = new URLSearchParams({ page: String(page) });
  if (from) query.set("from", from);
  if (to) query.set("to", to);
  if (action) query.set("action", action);
  if (actorId) query.set("actorId", actorId);
  const log = useQuery({
    queryKey: ["audit-log", tenantId, query.toString()],
    queryFn: () => api<Page>(`/api/v1/tenant/${tenantId}/audit-logs?${query}`),
    placeholderData: (previous) => previous,
  });
  const filter = (set: (v: string) => void) => (value: string) => {
    set(value);
    setPage(0);
  };
  return (
    <>
      <div className="eyebrow">ADMINISTRATION</div>
      <h1>Audit log</h1>
      <p className="intro">Who changed what in this company, newest first.</p>
      <section className="panel form-panel admin-form">
        <div className="form-grid">
          <Field label="From">
            <input
              type="date"
              value={from}
              onChange={(e) => filter(setFrom)(e.target.value)}
            />
          </Field>
          <Field label="To">
            <input
              type="date"
              min={from}
              value={to}
              onChange={(e) => filter(setTo)(e.target.value)}
            />
          </Field>
          <Field label="Action">
            <select
              value={action}
              onChange={(e) => filter(setAction)(e.target.value)}
            >
              <option value="">All actions</option>
              {log.data?.actions.map((a) => (
                <option key={a} value={a}>
                  {sentence(a)}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Person">
            <select
              value={actorId}
              onChange={(e) => filter(setActorId)(e.target.value)}
            >
              <option value="">Everyone</option>
              {log.data?.actors.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
          </Field>
        </div>
      </section>
      <section className="panel">
        {log.isPending ? (
          <Loading />
        ) : log.error ? (
          <ErrorState error={log.error} retry={() => log.refetch()} />
        ) : !log.data.items.length ? (
          <EmptyState title="Nothing to show">
            No changes match these filters.
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap audit-table">
              <table>
                <thead>
                  <tr>
                    <th>When</th>
                    <th>Who</th>
                    <th>What</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {log.data.items.map((i) => (
                    <tr
                      key={i.id}
                      title={`Record ${i.targetId}, reference ${i.correlationId}`}
                    >
                      <td data-label="When">
                        {formatMoment(
                          i.occurredAt,
                          log.data.dateFormat,
                          log.data.timeZone,
                          true,
                        )}
                      </td>
                      <td data-label="Who">{i.actor ?? "Unknown"}</td>
                      <td data-label="What">{sentence(i.action)}</td>
                      <td data-label="Details">{i.details ?? "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="admin-actions">
              <button
                className="secondary"
                disabled={page === 0}
                onClick={() => setPage(page - 1)}
              >
                Previous
              </button>
              <span className="admin-hint">
                {log.data.total} changes, page {page + 1} of{" "}
                {Math.max(1, Math.ceil(log.data.total / log.data.size))}
              </span>
              <button
                className="secondary"
                disabled={(page + 1) * log.data.size >= log.data.total}
                onClick={() => setPage(page + 1)}
              >
                Next
              </button>
            </div>
          </>
        )}
      </section>
    </>
  );
}
