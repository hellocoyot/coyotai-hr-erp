import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import { ErrorState, Loading, EmptyState, Status } from "../components";
import { Field } from "../people/EmployeeForms";
import { base, useMasters, formatDate } from "../people/api";
import type { PeopleProps } from "../people/types";
import type { Configuration, Definition, Kind } from "./types";
import type { Route } from "./Approvals";

export const localDate = () => new Date().toLocaleDateString("en-CA");
const names: Record<Kind, string> = {
  WORK_CALENDAR: "Work calendars",
  HOLIDAY_CALENDAR: "Holiday calendars",
  SHIFT: "Shifts",
  ATTENDANCE_POLICY: "Attendance policies",
};
function defaults(kind: Kind): Configuration {
  const c: Configuration = {
    workCalendar: null,
    holidayCalendar: null,
    shift: null,
    attendancePolicy: null,
  };
  if (kind === "WORK_CALENDAR")
    c.workCalendar = {
      cycleAnchor: localDate(),
      workingPattern: Array(7).fill(true),
      exceptions: {},
      branchId: null,
      employeeCategoryId: null,
    };
  if (kind === "HOLIDAY_CALENDAR")
    c.holidayCalendar = {
      year: new Date().getFullYear(),
      country: "",
      region: null,
      branchId: null,
      overlapRule: "WEEKLY_OFF_WINS",
      holidays: [],
    };
  if (kind === "SHIFT")
    c.shift = {
      type: "FIXED",
      startTime: "09:00",
      endTime: "18:00",
      expectedMinutes: 480,
      unpaidBreakMinutes: 60,
      clockInBeforeMinutes: 60,
      clockOutAfterMinutes: 60,
      minimumRestMinutes: 600,
    };
  if (kind === "ATTENDANCE_POLICY")
    c.attendancePolicy = {
      fullDayMinutes: 480,
      halfDayMinutes: 240,
      lateGraceMinutes: 0,
      earlyGraceMinutes: 0,
      duplicateWindowSeconds: 0,
      webPunchAllowed: false,
      inferUnknownDirection: false,
    };
  return c;
}
export function TimeConfiguration({ tenantId, permissions }: PeopleProps) {
  const [kind, setKind] = useState<Kind>("WORK_CALENDAR");
  const [editing, setEditing] = useState<Definition | null | undefined>();
  const cache = useQueryClient();
  const q = useQuery({
    queryKey: ["time-definitions", tenantId],
    queryFn: () => api<Definition[]>(`${base(tenantId)}/time/definitions`),
  });
  const status = useMutation({
    mutationFn: (d: Definition) =>
      writeApi(
        `${base(tenantId)}/time/definitions/${d.id}/status`,
        {
          expectedVersion: d.version,
          status: d.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
        },
        "PATCH",
      ),
    onSuccess: () =>
      cache.invalidateQueries({ queryKey: ["time-definitions", tenantId] }),
  });
  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">TIME CONFIGURATION</div>
          <h1>Build your working rhythm</h1>
          <p className="intro">
            Publish calendar, shift and policy versions. Existing schedules keep
            the rules they were assigned.
          </p>
        </div>
        {permissions.has("time.configuration.manage") && (
          <button className="primary" onClick={() => setEditing(null)}>
            Create definition
          </button>
        )}
      </div>
      <div
        className="profile-tabs"
        role="tablist"
        aria-label="Time configuration kinds"
      >
        {(Object.keys(names) as Kind[]).map((k) => (
          <button
            key={k}
            role="tab"
            aria-selected={kind === k}
            onClick={() => {
              setKind(k);
              setEditing(undefined);
            }}
          >
            {names[k]}
          </button>
        ))}
      </div>
      {editing !== undefined && (
        <DefinitionForm
          key={editing?.id ?? kind}
          tenantId={tenantId}
          kind={kind}
          prior={editing}
          done={() => {
            setEditing(undefined);
            void cache.invalidateQueries({
              queryKey: ["time-definitions", tenantId],
            });
          }}
        />
      )}
      {status.error && <ErrorState error={status.error} />}
      <section className="panel">
        {q.isPending ? (
          <Loading />
        ) : q.error ? (
          <ErrorState error={q.error} />
        ) : !q.data.filter((d) => d.kind === kind).length ? (
          <EmptyState title="No definitions yet">
            Create the calendar or rules your organization uses. Nothing is
            assigned to employees until you schedule it.
          </EmptyState>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Code</th>
                  <th>Version</th>
                  <th>Effective from</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {q.data
                  .filter((d) => d.kind === kind)
                  .map((d) => (
                    <tr key={d.id}>
                      <td>{d.name}</td>
                      <td>{d.code}</td>
                      <td>{d.version}</td>
                      <td>{formatDate(d.effectiveFrom)}</td>
                      <td>
                        <Status value={d.status} />
                      </td>
                      <td>
                        {permissions.has("time.configuration.manage") && (
                          <div className="button-row">
                            <button
                              className="secondary"
                              onClick={() => setEditing(d)}
                            >
                              Publish revision
                            </button>
                            <button
                              className="text-button"
                              disabled={status.isPending}
                              onClick={() => status.mutate(d)}
                            >
                              {d.status === "ACTIVE"
                                ? "Deactivate"
                                : "Reactivate"}
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
function DefinitionForm({
  tenantId,
  kind,
  prior,
  done,
}: {
  tenantId: string;
  kind: Kind;
  prior: Definition | null;
  done: () => void;
}) {
  const [code, setCode] = useState(prior?.code ?? "");
  const [name, setName] = useState(prior?.name ?? "");
  const [effective, setEffective] = useState(
    prior?.effectiveFrom ?? localDate(),
  );
  const [c, setC] = useState<Configuration>(
    prior?.configuration ?? defaults(kind),
  );
  const masters = useMasters(tenantId);
  const [exceptionDate, setExceptionDate] = useState("");
  const save = useMutation({
    mutationFn: () =>
      writeApi(
        `${base(tenantId)}/time/definitions${prior ? `/${prior.id}/versions` : ""}`,
        {
          kind,
          code,
          name,
          effectiveFrom: effective,
          expectedVersion: prior?.version ?? 0,
          configuration: c,
        },
      ),
    onSuccess: done,
  });
  const w = c.workCalendar,
    h = c.holidayCalendar,
    s = c.shift,
    p = c.attendancePolicy;
  const routes = useQuery({
    queryKey: ["workflow-route-versions", tenantId],
    queryFn: () => api<Route[]>(`${base(tenantId)}/workflows/route-versions`),
    enabled: kind === "ATTENDANCE_POLICY",
  });
  return (
    <form
      className="panel edit-panel"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h2>
        {prior
          ? "Publish a new version"
          : `Create ${names[kind].toLowerCase()}`}
      </h2>
      <div className="form-grid">
        <Field label="Code *">
          <input
            required
            pattern="[A-Z0-9][A-Z0-9_-]{1,39}"
            maxLength={40}
            disabled={!!prior}
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
          />
        </Field>
        <Field label="Name *">
          <input
            required
            maxLength={200}
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </Field>
        <Field label="Effective from *">
          <input
            required
            type="date"
            value={effective}
            onChange={(e) => setEffective(e.target.value)}
          />
        </Field>
      </div>
      {w && (
        <>
          <h3>Repeating work pattern</h3>
          <p>
            Day one is the cycle anchor below. Mark working days; unchecked days
            are weekly offs. Add weeks for rotations or alternate Saturdays.
          </p>
          <div className="form-grid">
            <Field label="Cycle anchor *">
              <input
                required
                type="date"
                value={w.cycleAnchor}
                onChange={(e) =>
                  setC({
                    ...c,
                    workCalendar: { ...w, cycleAnchor: e.target.value },
                  })
                }
              />
            </Field>
            <Field label="Applicable branch">
              <select
                value={w.branchId ?? ""}
                onChange={(e) =>
                  setC({
                    ...c,
                    workCalendar: { ...w, branchId: e.target.value || null },
                  })
                }
              >
                <option value="">All branches</option>
                {masters.data?.branches.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Employee category">
              <select
                value={w.employeeCategoryId ?? ""}
                onChange={(e) =>
                  setC({
                    ...c,
                    workCalendar: {
                      ...w,
                      employeeCategoryId: e.target.value || null,
                    },
                  })
                }
              >
                <option value="">All categories</option>
                {masters.data?.["employee-categories"].map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </Field>
          </div>
          <div className="work-pattern">
            {w.workingPattern.map((working, i) => (
              <label key={i}>
                <input
                  type="checkbox"
                  checked={working}
                  onChange={(e) =>
                    setC({
                      ...c,
                      workCalendar: {
                        ...w,
                        workingPattern: w.workingPattern.map((x, j) =>
                          i === j ? e.target.checked : x,
                        ),
                      },
                    })
                  }
                />
                <span>
                  Week {Math.floor(i / 7) + 1} ·{" "}
                  {new Date(`${w.cycleAnchor}T12:00:00Z`).getTime()
                    ? new Date(
                        new Date(`${w.cycleAnchor}T12:00:00Z`).getTime() +
                          i * 86400000,
                      ).toLocaleDateString(undefined, {
                        weekday: "short",
                        timeZone: "UTC",
                      })
                    : `Day ${i + 1}`}
                </span>
              </label>
            ))}
          </div>
          <div className="button-row">
            <button
              type="button"
              className="secondary"
              disabled={w.workingPattern.length >= 56}
              onClick={() =>
                setC({
                  ...c,
                  workCalendar: {
                    ...w,
                    workingPattern: [
                      ...w.workingPattern,
                      ...Array(7).fill(true),
                    ],
                  },
                })
              }
            >
              Add week
            </button>
            <button
              type="button"
              className="secondary"
              disabled={w.workingPattern.length <= 7}
              onClick={() =>
                setC({
                  ...c,
                  workCalendar: {
                    ...w,
                    workingPattern: w.workingPattern.slice(0, -7),
                  },
                })
              }
            >
              Remove last week
            </button>
          </div>
          <h3>Date exceptions</h3>
          {Object.entries(w.exceptions).map(([date, working]) => (
            <div key={date} className="button-row">
              <span>{formatDate(date)}</span>
              <label>
                <input
                  type="checkbox"
                  checked={working}
                  onChange={(e) =>
                    setC({
                      ...c,
                      workCalendar: {
                        ...w,
                        exceptions: {
                          ...w.exceptions,
                          [date]: e.target.checked,
                        },
                      },
                    })
                  }
                />{" "}
                Working day
              </label>
              <button
                type="button"
                className="text-button"
                onClick={() =>
                  setC({
                    ...c,
                    workCalendar: {
                      ...w,
                      exceptions: Object.fromEntries(
                        Object.entries(w.exceptions).filter(
                          ([k]) => k !== date,
                        ),
                      ),
                    },
                  })
                }
              >
                Remove exception
              </button>
            </div>
          ))}
          <div className="button-row">
            <Field label="Exception date">
              <input
                type="date"
                value={exceptionDate}
                onChange={(e) => setExceptionDate(e.target.value)}
              />
            </Field>
            <button
              type="button"
              className="secondary"
              disabled={!exceptionDate}
              onClick={() =>
                setC({
                  ...c,
                  workCalendar: {
                    ...w,
                    exceptions: { ...w.exceptions, [exceptionDate]: true },
                  },
                })
              }
            >
              Add date
            </button>
          </div>
        </>
      )}
      {h && (
        <>
          <h3>Holiday calendar</h3>
          <div className="form-grid">
            <Field label="Calendar year *">
              <input
                type="number"
                min={1900}
                max={2200}
                required
                value={h.year}
                onChange={(e) =>
                  setC({
                    ...c,
                    holidayCalendar: { ...h, year: Number(e.target.value) },
                  })
                }
              />
            </Field>
            <Field label="Country code *">
              <input
                required
                placeholder="Two-letter country code"
                pattern="[A-Z]{2}"
                maxLength={2}
                value={h.country}
                onChange={(e) =>
                  setC({
                    ...c,
                    holidayCalendar: {
                      ...h,
                      country: e.target.value.toUpperCase(),
                    },
                  })
                }
              />
            </Field>
            <Field label="State / region">
              <input
                value={h.region ?? ""}
                maxLength={100}
                onChange={(e) =>
                  setC({
                    ...c,
                    holidayCalendar: { ...h, region: e.target.value || null },
                  })
                }
              />
            </Field>
            <Field label="Applicable branch">
              <select
                value={h.branchId ?? ""}
                onChange={(e) =>
                  setC({
                    ...c,
                    holidayCalendar: { ...h, branchId: e.target.value || null },
                  })
                }
              >
                <option value="">All branches</option>
                {masters.data?.branches.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Holiday on a weekly off">
              <select
                value={h.overlapRule}
                onChange={(e) =>
                  setC({
                    ...c,
                    holidayCalendar: { ...h, overlapRule: e.target.value },
                  })
                }
              >
                <option value="WEEKLY_OFF_WINS">Keep weekly off</option>
                <option value="HOLIDAY_WINS">Classify as holiday</option>
              </select>
            </Field>
          </div>
          {h.holidays.map((holiday, i) => (
            <div className="form-grid task-editor" key={i}>
              <Field label={`Holiday ${i + 1} name *`}>
                <input
                  required
                  value={holiday.name}
                  maxLength={200}
                  onChange={(e) =>
                    setC({
                      ...c,
                      holidayCalendar: {
                        ...h,
                        holidays: h.holidays.map((x, j) =>
                          i === j ? { ...x, name: e.target.value } : x,
                        ),
                      },
                    })
                  }
                />
              </Field>
              <Field label="Holiday date *">
                <input
                  required
                  type="date"
                  value={holiday.date}
                  onChange={(e) =>
                    setC({
                      ...c,
                      holidayCalendar: {
                        ...h,
                        holidays: h.holidays.map((x, j) =>
                          i === j ? { ...x, date: e.target.value } : x,
                        ),
                      },
                    })
                  }
                />
              </Field>
              <Field label="Holiday type">
                <select
                  value={holiday.type}
                  onChange={(e) =>
                    setC({
                      ...c,
                      holidayCalendar: {
                        ...h,
                        holidays: h.holidays.map((x, j) =>
                          i === j ? { ...x, type: e.target.value } : x,
                        ),
                      },
                    })
                  }
                >
                  {["NATIONAL", "REGIONAL", "COMPANY", "SPECIAL"].map((t) => (
                    <option key={t}>{t}</option>
                  ))}
                </select>
              </Field>
              <label>
                <input
                  type="checkbox"
                  checked={holiday.halfDay}
                  onChange={(e) =>
                    setC({
                      ...c,
                      holidayCalendar: {
                        ...h,
                        holidays: h.holidays.map((x, j) =>
                          i === j ? { ...x, halfDay: e.target.checked } : x,
                        ),
                      },
                    })
                  }
                />{" "}
                Half day
              </label>
              <button
                type="button"
                className="text-button"
                onClick={() =>
                  setC({
                    ...c,
                    holidayCalendar: {
                      ...h,
                      holidays: h.holidays.filter((_, j) => j !== i),
                    },
                  })
                }
              >
                Remove holiday
              </button>
            </div>
          ))}
          <button
            type="button"
            className="secondary"
            onClick={() =>
              setC({
                ...c,
                holidayCalendar: {
                  ...h,
                  holidays: [
                    ...h.holidays,
                    {
                      name: "",
                      date: "",
                      type: "COMPANY",
                      halfDay: false,
                      optional: false,
                    },
                  ],
                },
              })
            }
          >
            Add holiday
          </button>
          <p className="form-hint">
            Optional-holiday selection and copying calendars to another year
            remain under development.
          </p>
        </>
      )}
      {s && (
        <>
          <h3>Shift timing and breaks</h3>
          <div className="form-grid">
            <Field label="Shift type">
              <select
                value={s.type}
                onChange={(e) =>
                  setC({ ...c, shift: { ...s, type: e.target.value } })
                }
              >
                {["FIXED", "FLEXIBLE", "ROTATIONAL", "OVERNIGHT"].map((t) => (
                  <option key={t}>{t}</option>
                ))}
              </select>
            </Field>
            {(["startTime", "endTime"] as const).map((k, i) => (
              <Field key={k} label={i ? "End time *" : "Start time *"}>
                <input
                  required
                  type="time"
                  value={s[k]}
                  onChange={(e) =>
                    setC({ ...c, shift: { ...s, [k]: e.target.value } })
                  }
                />
              </Field>
            ))}
            {(
              [
                ["expectedMinutes", "Expected working minutes"],
                ["unpaidBreakMinutes", "Unpaid break minutes"],
                [
                  "clockInBeforeMinutes",
                  "Clock-in window before start (minutes)",
                ],
                [
                  "clockOutAfterMinutes",
                  "Clock-out window after end (minutes)",
                ],
                ["minimumRestMinutes", "Minimum rest between shifts (minutes)"],
              ] as const
            ).map(([k, label]) => (
              <Field key={k} label={label}>
                <input
                  required
                  type="number"
                  min={k === "expectedMinutes" ? 1 : 0}
                  max={1440}
                  value={s[k]}
                  onChange={(e) =>
                    setC({ ...c, shift: { ...s, [k]: Number(e.target.value) } })
                  }
                />
              </Field>
            ))}
          </div>
          <p className="form-hint">
            End times at or before start continue into the next date. Flexible
            shifts use worked-hour thresholds without late or early flags. Split
            shifts are not supported yet.
          </p>
        </>
      )}
      {p && (
        <>
          <h3>Calculation rules</h3>
          <div className="form-grid">
            {(
              [
                ["fullDayMinutes", "Full-day minimum minutes"],
                ["halfDayMinutes", "Half-day minimum minutes"],
                ["lateGraceMinutes", "Late grace minutes"],
                ["earlyGraceMinutes", "Early-out grace minutes"],
                ["duplicateWindowSeconds", "Near-duplicate window seconds"],
              ] as const
            ).map(([k, label]) => (
              <Field key={k} label={label}>
                <input
                  required
                  type="number"
                  min={k === "fullDayMinutes" || k === "halfDayMinutes" ? 1 : 0}
                  max={k === "duplicateWindowSeconds" ? 3600 : 1440}
                  value={p[k]}
                  onChange={(e) =>
                    setC({
                      ...c,
                      attendancePolicy: { ...p, [k]: Number(e.target.value) },
                    })
                  }
                />
              </Field>
            ))}
          </div>
          <label className="check-field">
            <input
              type="checkbox"
              checked={p.webPunchAllowed}
              onChange={(e) =>
                setC({
                  ...c,
                  attendancePolicy: { ...p, webPunchAllowed: e.target.checked },
                })
              }
            />{" "}
            Allow employees to punch through the employee portal
          </label>
          <label className="check-field">
            <input
              type="checkbox"
              checked={p.inferUnknownDirection}
              onChange={(e) =>
                setC({
                  ...c,
                  attendancePolicy: {
                    ...p,
                    inferUnknownDirection: e.target.checked,
                  },
                })
              }
            />{" "}
            Infer alternating IN / OUT when an imported event has no direction
          </label>
          <p className="form-hint">
            Unknown directions otherwise remain unresolved. Matching intervals
            excludes off-clock breaks before deducting any remaining configured
            unpaid break.
          </p>
        </>
      )}
      {p && (
        <>
          <h3>Missing-punch regularization</h3>
          <div className="form-grid">
            <Field label="Approval route">
              <select
                value={p.regularizationRouteVersionId ?? ""}
                onChange={(e) =>
                  setC({
                    ...c,
                    attendancePolicy: {
                      ...p,
                      regularizationRouteVersionId: e.target.value || null,
                      regularizationDeadlineDays: e.target.value
                        ? (p.regularizationDeadlineDays ?? 7)
                        : null,
                    },
                  })
                }
              >
                <option value="">Regularization disabled</option>
                {routes.data
                  ?.filter((r) => r.domain === "REGULARIZATION")
                  .map((r) => (
                    <option key={r.versionId} value={r.versionId}>
                      {r.name} · v{r.version}
                    </option>
                  ))}
              </select>
            </Field>
            {p.regularizationRouteVersionId && (
              <Field label="Correction deadline after work date (days)">
                <input
                  required
                  type="number"
                  min={0}
                  max={365}
                  value={p.regularizationDeadlineDays ?? 0}
                  onChange={(e) =>
                    setC({
                      ...c,
                      attendancePolicy: {
                        ...p,
                        regularizationDeadlineDays: Number(e.target.value),
                      },
                    })
                  }
                />
              </Field>
            )}
          </div>
          {routes.error && <ErrorState error={routes.error} />}
          <p className="form-hint">
            Enable a published approval route to let employees request missing
            IN/OUT events. Approved requests add audited adjustments and
            recalculate open attendance.
          </p>
        </>
      )}
      {save.error && <ErrorState error={save.error} />}
      <div className="button-row">
        <button className="primary" disabled={save.isPending}>
          {save.isPending ? "Publishing…" : "Publish version"}
        </button>
        <button type="button" className="secondary" onClick={done}>
          Cancel
        </button>
      </div>
    </form>
  );
}
