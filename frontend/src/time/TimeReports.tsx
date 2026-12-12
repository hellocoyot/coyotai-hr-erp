import { useState } from "react";
import { base, useMasters } from "../people/api";
import { Field } from "../people/EmployeeForms";
import { EmptyState, ErrorState } from "../components";
import { downloadCsv } from "../api";
import type { PeopleProps } from "../people/types";
import { localDate } from "./TimeConfiguration";

export function TimeReports({ tenantId, permissions }: PeopleProps) {
  const [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(localDate()),
    [year, setYear] = useState(new Date().getFullYear()),
    [branch, setBranch] = useState(""),
    [department, setDepartment] = useState("");
  const masters = useMasters(tenantId);
  const [downloadError, setDownloadError] = useState<Error | null>(null);
  const [downloading, setDownloading] = useState("");
  async function download(kind: string) {
    setDownloadError(null);
    setDownloading(kind);
    try {
      await downloadCsv(
        `${base(tenantId)}/reports/${kind}.csv?from=${from}&to=${to}&year=${year}&branchId=${branch}&departmentId=${department}`,
        `${kind}.csv`,
      );
    } catch (error) {
      setDownloadError(error as Error);
    } finally {
      setDownloading("");
    }
  }
  const reports = [
    ["attendance", "Daily / monthly attendance", "attendance.export"],
    ["leave", "Leave application history", "leave.export"],
    ["balances", "Leave balance reconciliation", "leave.export"],
    ["overtime", "Approved overtime & comp-off", "overtime.export"],
  ] as const;
  if (!reports.some(([, , permission]) => permissions.has(permission)))
    return (
      <EmptyState title="Report access unavailable">
        Your role does not permit these exports.
      </EmptyState>
    );
  return (
    <>
      <div className="eyebrow">TIME & LEAVE REPORTS</div>
      <h1>Records you can reconcile</h1>
      <p className="intro">
        Exports use the same stored calculations, request history and immutable
        ledger as the working screens.
      </p>
      <section className="panel">
        <h2>Report filters</h2>
        <div className="form-grid">
          <Field label="From">
            <input
              type="date"
              required
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
          </Field>
          <Field label="To">
            <input
              type="date"
              required
              value={to}
              onChange={(e) => setTo(e.target.value)}
            />
          </Field>
          <Field label="Balance year">
            <input
              type="number"
              min={1900}
              max={2200}
              value={year}
              onChange={(e) => setYear(Number(e.target.value))}
            />
          </Field>
          <Field label="Branch">
            <select value={branch} onChange={(e) => setBranch(e.target.value)}>
              <option value="">All authorized branches</option>
              {masters.data?.branches.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Department">
            <select
              value={department}
              onChange={(e) => setDepartment(e.target.value)}
            >
              <option value="">All authorized departments</option>
              {masters.data?.departments.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </Field>
        </div>
        <p className="form-hint">
          Attendance and overtime use work date; application history includes
          requests overlapping the range. Leave balances use the selected year
          and current organizational assignment. Exports are limited to 5,000
          rows and a 366-day date range; narrow filters when needed.
        </p>
        <div className="button-row">
          {reports
            .filter(([, , permission]) => permissions.has(permission))
            .map(([kind, label]) => (
              <button
                className="button secondary"
                key={kind}
                disabled={!!downloading}
                onClick={() => void download(kind)}
              >
                {downloading === kind ? "Exporting…" : `${label} · CSV`}
              </button>
            ))}
        </div>
        {downloadError && <ErrorState error={downloadError} />}
      </section>
    </>
  );
}
