export type Kind =
  "WORK_CALENDAR" | "HOLIDAY_CALENDAR" | "SHIFT" | "ATTENDANCE_POLICY";
export type WorkCalendar = {
  cycleAnchor: string;
  workingPattern: boolean[];
  exceptions: Record<string, boolean>;
  branchId: string | null;
  employeeCategoryId: string | null;
};
export type Holiday = {
  name: string;
  date: string;
  type: string;
  halfDay: boolean;
  optional: boolean;
};
export type HolidayCalendar = {
  year: number;
  country: string;
  region: string | null;
  branchId: string | null;
  overlapRule: string;
  holidays: Holiday[];
};
export type Shift = {
  type: string;
  startTime: string;
  endTime: string;
  expectedMinutes: number;
  unpaidBreakMinutes: number;
  clockInBeforeMinutes: number;
  clockOutAfterMinutes: number;
  minimumRestMinutes: number;
};
export type AttendancePolicy = {
  fullDayMinutes: number;
  halfDayMinutes: number;
  lateGraceMinutes: number;
  earlyGraceMinutes: number;
  duplicateWindowSeconds: number;
  webPunchAllowed: boolean;
  inferUnknownDirection: boolean;
  regularizationDeadlineDays?: number | null;
  regularizationRouteVersionId?: string | null;
};
export type Configuration = {
  workCalendar: WorkCalendar | null;
  holidayCalendar: HolidayCalendar | null;
  shift: Shift | null;
  attendancePolicy: AttendancePolicy | null;
};
export type Definition = {
  id: string;
  kind: Kind;
  code: string;
  name: string;
  status: string;
  version: number;
  versionId: string;
  effectiveFrom: string;
  configuration: Configuration;
};
export type Schedule = {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  workDate: string;
  legalEntityId: string;
  branchId: string;
  departmentId: string;
  timeZone: string;
  startAt: string;
  endAt: string;
  dayType: string;
  shiftVersionId: string;
  workCalendarVersionId: string;
  holidayCalendarVersionId: string | null;
  policyVersionId: string;
  shiftName: string;
  reason: string;
  status: string;
};
export type Punch = {
  id: string;
  source: string;
  sourceId: string;
  eventKey: string;
  punchType: string;
  occurredAt: string;
  recordedAt: string;
};
export type Daily = {
  id: string;
  scheduleId: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  workDate: string;
  revision: number;
  status: string;
  grossMinutes: number;
  breakMinutes: number;
  netMinutes: number;
  lateMinutes: number;
  earlyMinutes: number;
  firstIn: string | null;
  lastOut: string | null;
  exceptions: string[];
  calculatedAt: string;
};
export type Detail = {
  schedule: Schedule;
  punches: Punch[];
  revisions: Daily[];
  calculation: {
    pairs: {
      inId: string;
      outId: string;
      inAt: string;
      outAt: string;
      minutes: number;
    }[];
    normalized: { eventId: string; direction: string; disposition: string }[];
  } | null;
  scheduleHistory: {action:string;reason:string;created_at:string}[];
};
export type Period = {
  id: string;
  legalEntityId: string;
  name: string;
  fromDate: string;
  toDate: string;
  status: string;
  version: number;
  finalizedAt: string | null;
};
