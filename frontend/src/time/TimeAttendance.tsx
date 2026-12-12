import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, employeeBase, useMasters, formatDate } from "../people/api";
import type { Page, Employee, PeopleProps } from "../people/types";
import type { Daily, Definition, Detail, Schedule, Period } from "./types";
import { localDate } from "./TimeConfiguration";

function time(at: string | null, zone?: string) {
  return at
    ? new Date(at).toLocaleString(undefined, {
        timeZone: zone,
        dateStyle: "medium",
        timeStyle: "short",
      })
    : "—";
}
function hours(minutes: number) {
  return `${Math.floor(minutes / 60)}h ${minutes % 60}m`;
}
export function TimeAttendance({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const [search, setSearch] = useState("");
  const [day, setDay] = useState(localDate());
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState("");
  const [exception, setException] = useState("");
  const [branch, setBranch] = useState("");
  const [department, setDepartment] = useState("");
  const masters = useMasters(tenantId, !own);
  const q = useQuery({
    queryKey: [
      "attendance",
      tenantId,
      own,
      day,
      page,
      status,
      exception,
      branch,
      department,
      search,
    ],
    queryFn: () =>
      api<Page<Daily>>(
        `${base(tenantId)}/${own ? "me/attendance" : "attendance/daily"}?from=${day}&to=${day}&page=${page}${own ? "" : `&status=${status}&exception=${exception}&branchId=${branch}&departmentId=${department}&search=${encodeURIComponent(search)}`}`,
      ),
  });
  const summary = useQuery({
    queryKey: ["attendance-summary", tenantId, day],
    queryFn: () =>
      api<Record<string, number>>(
        `${base(tenantId)}/attendance/summary?date=${day}`,
      ),
    enabled: !own,
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            {own ? "EMPLOYEE SELF-SERVICE" : "TIME & ATTENDANCE"}
          </div>
          <h1>{own ? "My attendance" : "Daily attendance"}</h1>
          <p className="intro">
            Worked intervals, calendar status and exceptions, from your actual
            schedules and punches.
          </p>
        </div>
        <Link
          className="button secondary"
          to={own ? "/self-service/schedule" : "/time/schedules"}
        >
          {own ? "My schedule & punching" : "View schedules & process"}
        </Link>
      </div>
      {!own && summary.data && (
        <div className="metric-grid">
          {[
            "PRESENT",
            "ABSENT",
            "ON_LEAVE",
            "LATE",
            "MISSING_PUNCH",
            "INCOMPLETE",
          ].map((s) => (
            <article className="metric" key={s}>
              <span>{s.replaceAll("_", " ").toLowerCase()}</span>
              <strong>{summary.data[s] ?? 0}</strong>
              <small>Processed records for selected date</small>
            </article>
          ))}
        </div>
      )}
      <div className="filter-bar">
        <Field label="Attendance date">
          <input
            required
            type="date"
            value={day}
            onChange={(e) => {
              setDay(e.target.value);
              setPage(0);
            }}
          />
        </Field>
        {!own && (
          <>
            <Field label="Employee search">
              <input
                maxLength={200}
                value={search}
                onChange={(e) => {
                  setSearch(e.target.value);
                  setPage(0);
                }}
                placeholder="Name or employee code"
              />
            </Field>
            <select
              aria-label="Attendance status"
              value={status}
              onChange={(e) => {
                setStatus(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All statuses</option>
              {[
                "PRESENT",
                "ABSENT",
                "HALF_DAY",
                "INCOMPLETE",
                "WEEKLY_OFF",
                "HOLIDAY",
              ].map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
            <select
              aria-label="Attendance exception"
              value={exception}
              onChange={(e) => {
                setException(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All exceptions</option>
              {[
                "LATE",
                "EARLY_OUT",
                "MISSING_IN",
                "MISSING_OUT",
                "UNDER_HOURS",
                "UNKNOWN_DIRECTION",
                "OVERTIME_CANDIDATE",
              ].map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
            <select
              aria-label="Attendance branch"
              value={branch}
              onChange={(e) => {
                setBranch(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All branches</option>
              {masters.data?.branches.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Attendance department"
              value={department}
              onChange={(e) => {
                setDepartment(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All departments</option>
              {masters.data?.departments.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </>
        )}
      </div>
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.items.length ? (
          <EmptyState title="No calculated attendance">
            Schedules and punch history remain available in the schedule view.
            HR can process attendance after a shift finishes.
          </EmptyState>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Employee</th>
                  <th>First in</th>
                  <th>Last out</th>
                  <th>Net worked</th>
                  <th>Status</th>
                  <th>Exceptions</th>
                  <th>Calculation</th>
                </tr>
              </thead>
              <tbody>
                {q.data.items.map((d) => (
                  <tr key={d.id}>
                    <td>
                      <Link
                        to={`${own ? "/self-service" : "/time"}/attendance/${d.scheduleId}`}
                      >
                        {d.employeeName}
                      </Link>
                      <small>{d.employeeCode}</small>
                    </td>
                    <td>{time(d.firstIn)}</td>
                    <td>{time(d.lastOut)}</td>
                    <td>{hours(d.netMinutes)}</td>
                    <td>
                      <Status value={d.status} />
                    </td>
                    <td>{d.exceptions.join(", ") || "—"}</td>
                    <td>Revision {d.revision}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {q.data && <Pager page={page} data={q.data} change={setPage} />}
      </section>
      {!own && permissions.has("attendance.finalize") && (
        <Link to="/time/periods">Attendance periods and finalization</Link>
      )}
    </>
  );
}
function Pager({
  page,
  data,
  change,
}: {
  page: number;
  data: Page<unknown>;
  change: (page: number) => void;
}) {
  return (
    <div className="pagination">
      <span>
        {data.total} records · Page {page + 1}
      </span>
      <div className="button-row">
        <button
          className="secondary"
          disabled={!page}
          onClick={() => change(page - 1)}
        >
          Previous
        </button>
        <button
          className="secondary"
          disabled={(page + 1) * data.size >= data.total}
          onClick={() => change(page + 1)}
        >
          Next
        </button>
      </div>
    </div>
  );
}

export function TimeSchedules({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const [calendar, setCalendar] = useState(false);
  const [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(localDate());
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [branch, setBranch] = useState("");
  const [department, setDepartment] = useState("");
  const masters = useMasters(tenantId, !own);
  const cache = useQueryClient();
  const q = useQuery({
    queryKey: [
      "time-schedules",
      tenantId,
      own,
      from,
      to,
      page,
      branch,
      department,
    ],
    queryFn: () =>
      api<Page<Schedule>>(
        `${base(tenantId)}/${own ? "me/shifts" : "shift-schedules"}?from=${from}&to=${to}&page=${page}${own ? "" : `&branchId=${branch}&departmentId=${department}`}`,
      ),
  });
  const process = useMutation({
    mutationFn: (scheduleIds: string[]) =>
      writeApi(`${base(tenantId)}/attendance/process`, { scheduleIds }),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: ["attendance"] });
      await cache.invalidateQueries({ queryKey: ["attendance-detail"] });
    },
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            {own ? "MY SCHEDULE" : "TIME & ATTENDANCE"}
          </div>
          <h1>{own ? "Your working days" : "Employee shift schedule"}</h1>
          <p className="intro">
            Resolved dates include working shifts, weekly offs and holidays.
            Times use each schedule’s time zone.
          </p>
        </div>
        {!own && permissions.has("time.schedule.manage") && (
          <button className="primary" onClick={() => setCreating(!creating)}>
            Assign shifts
          </button>
        )}
      </div>
      {creating && (
        <ScheduleForm
          tenantId={tenantId}
          done={() => {
            setCreating(false);
            void q.refetch();
          }}
        />
      )}
      <div className="filter-bar">
        <Field label="From date">
          <input
            type="date"
            required
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              setPage(0);
            }}
          />
        </Field>
        <Field label="To date">
          <input
            type="date"
            required
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              setPage(0);
            }}
          />
        </Field>
        <button
          className="secondary"
          onClick={() => {
            setFrom(localDate());
            setTo(localDate());
            setPage(0);
          }}
        >
          Today
        </button>
        {!own && (
          <>
            <select
              aria-label="Schedule branch"
              value={branch}
              onChange={(e) => {
                setBranch(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All branches</option>
              {masters.data?.branches.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Schedule department"
              value={department}
              onChange={(e) => {
                setDepartment(e.target.value);
                setPage(0);
              }}
            >
              <option value="">All departments</option>
              {masters.data?.departments.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
            </select>
          </>
        )}
      </div>
      {process.error && <ErrorState error={process.error} />}{" "}
      {process.isSuccess && (
        <p role="status">
          Attendance processed. Open a schedule to review its calculation.
        </p>
      )}
      <div className="button-row">
        <button
          className="secondary"
          onClick={() => {
            setTo(from);
            setPage(0);
            setCalendar(true);
          }}
        >
          Day view
        </button>
        <button
          className="secondary"
          onClick={() => {
            const end = new Date(`${from}T12:00:00`);
            end.setDate(end.getDate() + 6);
            setTo(end.toLocaleDateString("en-CA"));
            setPage(0);
            setCalendar(true);
          }}
        >
          Week view
        </button>
        <button
          className="secondary"
          onClick={() => {
            const start = new Date(`${from}T12:00:00`);
            start.setDate(1);
            const end = new Date(start);
            end.setMonth(end.getMonth() + 1);
            end.setDate(0);
            setFrom(start.toLocaleDateString("en-CA"));
            setTo(end.toLocaleDateString("en-CA"));
            setPage(0);
            setCalendar(true);
          }}
        >
          Month view
        </button>
        <button className="secondary" onClick={() => setCalendar(false)}>
          Table view
        </button>
      </div>
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.items.length ? (
          <EmptyState title="No assigned schedules">
            Choose another range or ask HR to resolve your calendar and shifts.
          </EmptyState>
        ) : calendar ? (
          <>
            <p>
              Showing {q.data.items.length} schedules on this page. Use
              pagination for the remaining records.
            </p>
            <div className="schedule-calendar">
              {[...new Set(q.data.items.map((s) => s.workDate))]
                .sort()
                .map((date) => (
                  <article className="schedule-day" key={date}>
                    <h3>{formatDate(date)}</h3>
                    {q.data.items
                      .filter((s) => s.workDate === date)
                      .map((s) => (
                        <Link
                          key={s.id}
                          to={`${own ? "/self-service" : "/time"}/attendance/${s.id}`}
                        >
                          <strong>{s.employeeName}</strong>
                          <small>
                            {s.shiftName} · {s.dayType.replaceAll("_", " ")}
                          </small>
                          <small>
                            {time(s.startAt, s.timeZone)} →{" "}
                            {time(s.endAt, s.timeZone)}
                          </small>
                        </Link>
                      ))}
                  </article>
                ))}
            </div>
          </>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Employee</th>
                  <th>Shift</th>
                  <th>Schedule</th>
                  <th>Calendar</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {q.data.items.map((s) => (
                  <tr key={s.id}>
                    <td>{formatDate(s.workDate)}</td>
                    <td>
                      {s.employeeName}
                      <small>{s.employeeCode}</small>
                    </td>
                    <td>{s.shiftName}</td>
                    <td>
                      {time(s.startAt, s.timeZone)}
                      <br />
                      {time(s.endAt, s.timeZone)}
                      <small>{s.timeZone}</small>
                    </td>
                    <td>
                      <Status value={s.dayType} />
                    </td>
                    <td>
                      <div className="button-row">
                        <Link
                          to={`${own ? "/self-service" : "/time"}/attendance/${s.id}`}
                        >
                          View {own ? "& punch" : "details"}
                        </Link>
                        {!own && permissions.has("attendance.process") && (
                          <button
                            className="secondary"
                            disabled={
                              process.isPending ||
                              new Date(s.endAt).getTime() > Date.now()
                            }
                            onClick={() => process.mutate([s.id])}
                          >
                            Process
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {q.data && <Pager page={page} data={q.data} change={setPage} />}
      </section>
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
  const [search, setSearch] = useState("");
  const [chosen, setChosen] = useState<Employee[]>([]);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(localDate());
  const [shift, setShift] = useState(""),
    [work, setWork] = useState(""),
    [holiday, setHoliday] = useState(""),
    [policy, setPolicy] = useState("");
  const [zone, setZone] = useState(
    Intl.DateTimeFormat().resolvedOptions().timeZone,
  );
  const [reason, setReason] = useState("");
  const [key] = useState(() => crypto.randomUUID());
  const [previewed, setPreviewed] = useState<Schedule[] | null>(null);
  const definitions = useQuery({
    queryKey: ["time-definition-versions", tenantId],
    queryFn: () =>
      api<Definition[]>(`${base(tenantId)}/time/definition-versions`),
  });
  const employees = useQuery({
    queryKey: ["schedule-employees", tenantId, search, includeInactive],
    queryFn: () =>
      api<Page<Employee>>(
        `${employeeBase(tenantId)}?search=${encodeURIComponent(search)}&recordStatus=${includeInactive ? "" : "ACTIVE"}&size=20`,
      ),
  });
  const command = useMutation({
    mutationFn: (preview: boolean) =>
      writeApi<Schedule[]>(
        `${base(tenantId)}/shift-assignments${preview ? "/preview" : ""}`,
        {
          requestKey: key,
          employeeIds: chosen.map((e) => e.id),
          fromDate: from,
          toDate: to,
          shiftVersionId: shift,
          workCalendarVersionId: work,
          holidayCalendarVersionId: holiday || null,
          policyVersionId: policy,
          timeZone: zone,
          reason,
        },
      ),
    onSuccess: (data, preview) => {
      if (preview) setPreviewed(data);
      else done();
    },
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        command.mutate(false);
      }}
      onChange={() => setPreviewed(null)}
    >
      <h2>Assign resolved schedules</h2>
      <Field label="Find employees">
        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search by name or employee code"
        />
      </Field>
      {employees.error && <ErrorState error={employees.error} />}
      <label className="check-field">
        <input
          type="checkbox"
          checked={includeInactive}
          onChange={(e) => setIncludeInactive(e.target.checked)}
        />{" "}
        Include inactive records for historical schedules
      </label>
      <div className="employee-picker">
        {employees.data?.items
          .filter((e) => e.recordStatus !== "DRAFT")
          .map((e) => (
            <label key={e.id}>
              <input
                type="checkbox"
                checked={chosen.some((c) => c.id === e.id)}
                onChange={(event) =>
                  setChosen(
                    event.target.checked
                      ? [...chosen, e]
                      : chosen.filter((c) => c.id !== e.id),
                  )
                }
              />
              {e.displayName} · {e.employeeCode}
              {e.recordStatus === "INACTIVE" ? " · inactive" : ""}
            </label>
          ))}
      </div>
      <p>
        {chosen.length} selected {chosen.map((e) => e.displayName).join(", ")}
      </p>
      <div className="form-grid">
        <Field label="From *">
          <input
            type="date"
            required
            value={from}
            onChange={(e) => setFrom(e.target.value)}
          />
        </Field>
        <Field label="To *">
          <input
            type="date"
            required
            value={to}
            onChange={(e) => setTo(e.target.value)}
          />
        </Field>
        {(
          [
            ["SHIFT", "Shift", shift, setShift],
            ["WORK_CALENDAR", "Work calendar", work, setWork],
            [
              "HOLIDAY_CALENDAR",
              "Holiday calendar (optional)",
              holiday,
              setHoliday,
            ],
            ["ATTENDANCE_POLICY", "Attendance policy", policy, setPolicy],
          ] as const
        ).map(([kind, label, value, set]) => (
          <Field key={kind} label={label}>
            <select
              required={kind !== "HOLIDAY_CALENDAR"}
              value={value}
              onChange={(e) => set(e.target.value)}
            >
              <option value="">Choose {label.toLowerCase()}</option>
              {definitions.data
                ?.filter((d) => d.kind === kind && d.status === "ACTIVE")
                .map((d) => (
                  <option key={d.versionId} value={d.versionId}>
                    {d.name} · v{d.version}
                  </option>
                ))}
            </select>
          </Field>
        ))}
        <Field label="IANA time zone *">
          <input
            required
            value={zone}
            onChange={(e) => setZone(e.target.value)}
            placeholder="Asia/Kolkata"
          />
        </Field>
        <Field label="Reason *">
          <input
            required
            maxLength={1000}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </Field>
      </div>
      {definitions.error && <ErrorState error={definitions.error} />}{" "}
      {command.error && <ErrorState error={command.error} />}{" "}
      {previewed && (
        <p role="status">
          No conflicts in {previewed.length} resolved dates.{" "}
          {previewed.filter((s) => s.dayType === "WORKING").length} working
          dates; {previewed.filter((s) => s.dayType !== "WORKING").length} off /
          holiday dates. Existing attendance will retain its original rules.
        </p>
      )}
      <div className="button-row">
        <button
          type="button"
          className="secondary"
          disabled={
            command.isPending ||
            !chosen.length ||
            !shift ||
            !work ||
            !policy ||
            !reason
          }
          onClick={() => command.mutate(true)}
        >
          Preview conflicts
        </button>
        <button className="primary" disabled={command.isPending || !previewed}>
          Assign schedules
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
      <p className="form-hint">
        Up to 50 employees and 93 dates per assignment. Every date is resolved
        from the repeating calendar pattern. Existing occurrences cannot be
        overwritten.
      </p>
    </form>
  );
}

export function AttendanceDetail({
  tenantId,
  permissions,
  own = false,
}: PeopleProps & { own?: boolean }) {
  const { id } = useParams();
  const cache = useQueryClient();
  const [direction, setDirection] = useState("IN");
  const [at, setAt] = useState("");
  const [sourceKey, setSourceKey] = useState("");
  const [requestKey, setRequestKey] = useState(() => crypto.randomUUID());
  const [cancelReason, setCancelReason] = useState("");
  const q = useQuery({
    queryKey: ["attendance-detail", tenantId, id, own],
    queryFn: () =>
      api<Detail>(
        `${base(tenantId)}/${own ? "me/" : ""}attendance/schedules/${id}`,
      ),
  });
  const punch = useMutation({
    mutationFn: () =>
      own
        ? writeApi(`${base(tenantId)}/me/attendance/punches`, {
            scheduleId: id,
            requestKey,
            punchType: direction,
          })
        : writeApi(`${base(tenantId)}/attendance/punches`, {
            scheduleId: id,
            source: "MANUAL",
            sourceId: "hr-entry",
            eventKey: sourceKey,
            punchType: direction,
            occurredAt: new Date(at).toISOString(),
          }),
    onSuccess: () => {
      setRequestKey(crypto.randomUUID());
      setSourceKey("");
      void q.refetch();
    },
  });
  const process = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/attendance/process`, { scheduleIds: [id] }),
    onSuccess: () => {
      void q.refetch();
      void cache.invalidateQueries({ queryKey: ["attendance"] });
    },
  });
  const cancel = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/shift-schedules/${id}/cancel`, {
        reason: cancelReason,
      }),
    onSuccess: () => {
      setCancelReason("");
      void q.refetch();
      void cache.invalidateQueries({ queryKey: ["time-schedules", tenantId] });
    },
  });
  if (q.isPending) return <Loading />;
  if (q.error) return <ErrorState error={q.error} />;
  const d = q.data,
    s = d.schedule,
    current = d.revisions[0];
  return (
    <>
      <Link
        className="back-link"
        to={own ? "/self-service/schedule" : "/time/schedules"}
      >
        ← Back to schedules
      </Link>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            ATTENDANCE DETAIL · {formatDate(s.workDate)}
          </div>
          <h1>{s.employeeName}</h1>
          <p className="intro">
            {s.shiftName} · {s.employeeCode} · {s.timeZone}
          </p>
        </div>
        <Status
          value={
            s.status === "CANCELLED"
              ? s.status
              : (current?.status ?? "NOT_PROCESSED")
          }
        />
      </div>
      <section className="panel">
        <h2>Scheduled work</h2>
        <p>
          {time(s.startAt, s.timeZone)} → {time(s.endAt, s.timeZone)}
        </p>
        <p>
          <Status value={s.dayType} /> · {s.reason}
        </p>
        {current ? (
          <div className="metric-grid">
            {[
              ["Gross worked", hours(current.grossMinutes)],
              ["Break deduction", hours(current.breakMinutes)],
              ["Net worked", hours(current.netMinutes)],
              ["Calculation", `Revision ${current.revision}`],
            ].map(([label, value]) => (
              <article className="metric" key={label}>
                <span>{label}</span>
                <strong>{value}</strong>
              </article>
            ))}
          </div>
        ) : (
          <p>No completed calculation yet. Punch history is shown below.</p>
        )}
        {current && (
          <p>
            {current.exceptions.length
              ? `Exceptions: ${current.exceptions.join(", ")}`
              : "No calculated exceptions."}
          </p>
        )}
      </section>
      {!own &&
        s.status === "ACTIVE" &&
        permissions.has("time.schedule.manage") &&
        !d.punches.length &&
        !d.revisions.length && (
          <form
            className="panel"
            onSubmit={(e) => {
              e.preventDefault();
              cancel.mutate();
            }}
          >
            <h2>Change an unused schedule</h2>
            <p>
              Cancel this open occurrence, then assign its replacement from the
              schedule screen. Recorded attendance and approved or pending leave
              prevent cancellation.
            </p>
            <Field label="Cancellation reason *">
              <input
                required
                maxLength={1000}
                value={cancelReason}
                onChange={(e) => setCancelReason(e.target.value)}
              />
            </Field>
            {cancel.error && <ErrorState error={cancel.error} />}
            <button className="secondary" disabled={cancel.isPending}>
              Cancel unused schedule
            </button>
          </form>
        )}
      {s.status === "ACTIVE" &&
        (own
          ? permissions.has("ess.attendance.punch")
          : permissions.has("attendance.punch.record")) && (
          <form
            className="panel"
            onSubmit={(e) => {
              e.preventDefault();
              punch.mutate();
            }}
          >
            <h2>{own ? "Record your attendance" : "Record a manual event"}</h2>
            <p>
              {own
                ? "Your current server time is recorded. The schedule policy and punching window must allow the action."
                : "Manual events are audited and retained. They never overwrite original device or employee events."}
            </p>
            <div className="form-grid">
              <Field label="Punch direction">
                <select
                  value={direction}
                  onChange={(e) => setDirection(e.target.value)}
                >
                  <option>IN</option>
                  <option>OUT</option>
                  {!own && <option>UNKNOWN</option>}
                </select>
              </Field>
              {!own && (
                <>
                  <Field label="Event time (your browser time zone) *">
                    <input
                      required
                      type="datetime-local"
                      value={at}
                      onChange={(e) => setAt(e.target.value)}
                    />
                  </Field>
                  <Field label="Unique source reference *">
                    <input
                      required
                      maxLength={100}
                      value={sourceKey}
                      onChange={(e) => setSourceKey(e.target.value)}
                    />
                  </Field>
                </>
              )}
            </div>
            {punch.error && <ErrorState error={punch.error} />}{" "}
            {punch.isSuccess && <p role="status">Attendance event recorded.</p>}
            <button className="primary" disabled={punch.isPending}>
              Record {direction.toLowerCase()}
            </button>
          </form>
        )}
      <section className="panel">
        <div className="section-heading">
          <h2>Immutable punch history</h2>
          {!own &&
            s.status === "ACTIVE" &&
            permissions.has("attendance.process") && (
              <button
                className="secondary"
                disabled={process.isPending || Date.parse(s.endAt) > Date.now()}
                onClick={() => process.mutate()}
              >
                Process attendance
              </button>
            )}
        </div>
        {process.error && <ErrorState error={process.error} />}
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Event time</th>
                <th>Direction</th>
                <th>Source</th>
                <th>Calculation disposition</th>
              </tr>
            </thead>
            <tbody>
              {d.punches.map((p) => (
                <tr key={p.id}>
                  <td>{time(p.occurredAt, s.timeZone)}</td>
                  <td>{p.punchType}</td>
                  <td>
                    {p.source}
                    <small>{p.sourceId}</small>
                  </td>
                  <td>
                    {d.calculation?.normalized.find((n) => n.eventId === p.id)
                      ?.disposition ?? "Not processed"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {!d.punches.length && <p>No events recorded for this schedule.</p>}
      </section>
      {d.calculation && (
        <section className="panel">
          <h2>Matched work intervals</h2>
          {d.calculation.pairs.map((pair) => (
            <p key={pair.inId}>
              {time(pair.inAt, s.timeZone)} → {time(pair.outAt, s.timeZone)} ·{" "}
              {hours(pair.minutes)}
            </p>
          ))}
        </section>
      )}
      {own &&
        s.status === "ACTIVE" &&
        permissions.has("ess.attendance.regularize") && (
          <Regularization tenantId={tenantId} schedule={s} />
        )}
      <section className="panel">
        <h2>Calculation history</h2>
        {d.scheduleHistory?.map((action, i) => (
          <p key={i}>
            {action.action} · {action.reason} · {time(action.created_at)}
          </p>
        ))}
        {d.revisions.map((r) => (
          <p key={r.id}>
            Revision {r.revision} · {r.status} · {hours(r.netMinutes)} ·{" "}
            {time(r.calculatedAt)}
          </p>
        ))}
      </section>
    </>
  );
}
function Regularization({
  tenantId,
  schedule,
}: {
  tenantId: string;
  schedule: Schedule;
}) {
  const [direction, setDirection] = useState("OUT"),
    [at, setAt] = useState(""),
    [reason, setReason] = useState("");
  const [requestKey, setRequestKey] = useState(() => crypto.randomUUID());
  const q = useQuery({
    queryKey: ["own-regularization", tenantId, schedule.id],
    queryFn: () =>
      api<
        {
          id: string;
          schedule_id: string;
          punch_type: string;
          occurred_at: string;
          reason: string;
          status: string;
        }[]
      >(`${base(tenantId)}/me/attendance/regularization`),
  });
  const save = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/me/attendance/regularization`, {
        requestKey,
        scheduleId: schedule.id,
        punchType: direction,
        occurredAt: new Date(at).toISOString(),
        reason,
      }),
    onSuccess: () => {
      setRequestKey(crypto.randomUUID());
      setReason("");
      void q.refetch();
    },
  });
  return (
    <section className="panel">
      <h2>Request a missing-punch correction</h2>
      <p>
        Corrections need the schedule’s configured approval route and must meet
        its deadline. Original punches stay unchanged.
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.mutate();
        }}
      >
        <div className="form-grid">
          <Field label="Missing direction">
            <select
              value={direction}
              onChange={(e) => setDirection(e.target.value)}
            >
              <option>IN</option>
              <option>OUT</option>
            </select>
          </Field>
          <Field label="Requested time (browser time zone) *">
            <input
              required
              type="datetime-local"
              value={at}
              onChange={(e) => setAt(e.target.value)}
            />
          </Field>
          <Field label="Reason *">
            <input
              required
              maxLength={1000}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </Field>
        </div>
        {save.error && <ErrorState error={save.error} />}{" "}
        {save.isSuccess && (
          <p role="status">Correction request submitted for approval.</p>
        )}
        <button className="primary" disabled={save.isPending}>
          Submit correction request
        </button>
      </form>
      {q.error && <ErrorState error={q.error} />}{" "}
      {q.data
        ?.filter((r) => r.schedule_id === schedule.id)
        .map((r) => (
          <p key={r.id}>
            {r.punch_type} · {new Date(r.occurred_at).toLocaleString()} ·{" "}
            <Status value={r.status} /> · {r.reason}
          </p>
        ))}
    </section>
  );
}

export function AttendancePeriods({ tenantId, permissions }: PeopleProps) {
  const [name, setName] = useState(""),
    [entity, setEntity] = useState(""),
    [from, setFrom] = useState(localDate()),
    [to, setTo] = useState(localDate());
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const masters = useMasters(tenantId);
  const q = useQuery({
    queryKey: ["attendance-periods", tenantId],
    queryFn: () => api<Period[]>(`${base(tenantId)}/attendance/periods`),
  });
  const create = useMutation({
    mutationFn: () =>
      writeApi(`${base(tenantId)}/attendance/periods`, {
        name,
        legalEntityId: entity,
        fromDate: from,
        toDate: to,
      }),
    onSuccess: () => {
      setName("");
      void q.refetch();
    },
  });
  const action = useMutation({
    mutationFn: (p: Period) =>
      writeApi(
        `${base(tenantId)}/attendance/periods/${p.id}/${p.status === "FINALIZED" ? "reopen" : "finalize"}`,
        { version: p.version, reason: reasons[p.id] },
      ),
    onSuccess: () => q.refetch(),
  });
  return (
    <>
      <div className="eyebrow">ATTENDANCE CONTROL</div>
      <h1>Attendance periods</h1>
      <p className="intro">
        Finalize reviewed attendance to freeze exact calculation revisions.
        Reopening requires a reason and leaves the previous snapshot intact.
      </p>
      {permissions.has("attendance.finalize") && (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            create.mutate();
          }}
        >
          <h2>Create period</h2>
          <div className="form-grid">
            <Field label="Period name *">
              <input
                required
                maxLength={200}
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Legal entity *">
              <select
                required
                value={entity}
                onChange={(e) => setEntity(e.target.value)}
              >
                <option value="">Choose entity</option>
                {masters.data?.["legal-entities"].map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="From *">
              <input
                required
                type="date"
                value={from}
                onChange={(e) => setFrom(e.target.value)}
              />
            </Field>
            <Field label="To *">
              <input
                required
                type="date"
                value={to}
                onChange={(e) => setTo(e.target.value)}
              />
            </Field>
          </div>
          {create.error && <ErrorState error={create.error} />}
          <button className="primary" disabled={create.isPending}>
            Create open period
          </button>
        </form>
      )}
      {action.error && <ErrorState error={action.error} />}
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.length ? (
          <EmptyState title="No attendance periods">
            Create a period after schedules have been assigned.
          </EmptyState>
        ) : (
          q.data.map((p) => (
            <article className="period-row" key={p.id}>
              <div>
                <h3>{p.name}</h3>
                <p>
                  {formatDate(p.fromDate)} — {formatDate(p.toDate)} ·{" "}
                  <Status value={p.status} />
                </p>
              </div>
              {permissions.has(
                p.status === "FINALIZED"
                  ? "attendance.reopen"
                  : "attendance.finalize",
              ) && (
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    action.mutate(p);
                  }}
                >
                  <Field
                    label={`${p.status === "FINALIZED" ? "Reopen" : "Finalize"} reason *`}
                  >
                    <input
                      required
                      maxLength={1000}
                      value={reasons[p.id] ?? ""}
                      onChange={(e) =>
                        setReasons({ ...reasons, [p.id]: e.target.value })
                      }
                    />
                  </Field>
                  <button className="secondary" disabled={action.isPending}>
                    {p.status === "FINALIZED"
                      ? "Reopen period"
                      : "Review & finalize"}
                  </button>
                </form>
              )}
            </article>
          ))
        )}
      </section>
    </>
  );
}
