export type Master = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  status: string;
  version: number;
  details: Record<string, string | number | null>;
};
export const masterKinds = [
  "legal-entities",
  "branches",
  "departments",
  "designations",
  "job-grades",
  "work-locations",
  "employment-types",
  "employee-categories",
] as const;
export type MasterKind = (typeof masterKinds)[number];
export type Masters = Record<MasterKind, Master[]>;
export type Employee = {
  id: string;
  employeeCode: string;
  firstName: string;
  middleName: string | null;
  lastName: string;
  displayName: string;
  workEmail: string | null;
  workPhone: string | null;
  recordStatus: string;
  version: number;
  legalEntityId: string | null;
  legalEntity: string | null;
  branchId: string | null;
  branch: string | null;
  departmentId: string | null;
  department: string | null;
  designationId: string | null;
  designation: string | null;
  jobGradeId: string | null;
  workLocationId: string | null;
  workLocation: string | null;
  employmentTypeId: string | null;
  employmentType: string | null;
  employeeCategoryId: string | null;
  employeeCategory: string | null;
  reportingManagerId: string | null;
  reportingManager: string | null;
  joiningDate: string | null;
  employmentStatus: string | null;
  probationStatus: string | null;
  probationEndDate: string | null;
  confirmationDate: string | null;
  effectiveFrom: string | null;
};
export type Page<T> = { items: T[]; total: number; page: number; size: number };
export type Summary = {
  total: number;
  active: number;
  probation: number;
  notice: number;
  inactive: number;
  drafts: number;
};
export type Basic = {
  firstName: string;
  middleName: string;
  lastName: string;
  displayName: string;
  workEmail: string;
  workPhone: string;
};
export type Personal = {
  dateOfBirth: string | null;
  gender: string;
  personalEmail: string;
  mobileNumber: string;
  alternateMobile: string;
  bloodGroup: string;
  maritalStatus: string;
  nationality: string;
  qualification: string;
  previousExperienceMonths: number | null;
  previousEmployer: string;
};
export type Address = {
  type: "CURRENT" | "PERMANENT";
  line1: string;
  line2: string;
  city: string;
  state: string;
  postalCode: string;
  country: string;
};
export type Contact = {
  name: string;
  relationship: string;
  mobile: string;
  alternate: string;
  primary: boolean;
};
export type Employment = {
  legalEntityId: string;
  branchId: string;
  departmentId: string;
  designationId: string;
  jobGradeId: string | null;
  workLocationId: string;
  employmentTypeId: string;
  employeeCategoryId: string | null;
  reportingManagerId: string | null;
  joiningDate: string;
  status: string;
  probationStatus: string;
  probationEndDate: string | null;
  confirmationDate: string | null;
};
export type Registration = {
  draftEmployment?: Record<string, string>;
  requestKey: string;
  draft: boolean;
  basic: Basic;
  personal: Personal;
  employment: Employment | null;
  addresses: Address[];
  contacts: Contact[];
  manualCode: string | null;
};
export type PersonalView = {
  personal: Personal | null;
  addresses: Address[];
  contacts: Contact[];
  version: number;
};
export type History = {
  id: string;
  eventType: string;
  previousValue: string | null;
  newValue: string;
  effectiveDate: string;
  reason: string;
  changedBy: string;
  changedAt: string;
};
export type PeopleProps = { tenantId: string; permissions: Set<string> };
export const emptyBasic: Basic = {
  firstName: "",
  middleName: "",
  lastName: "",
  displayName: "",
  workEmail: "",
  workPhone: "",
};
export const emptyPersonal: Personal = {
  dateOfBirth: null,
  gender: "",
  personalEmail: "",
  mobileNumber: "",
  alternateMobile: "",
  bloodGroup: "",
  maritalStatus: "",
  nationality: "",
  qualification: "",
  previousExperienceMonths: null,
  previousEmployer: "",
};
export const emptyEmployment: Employment = {
  legalEntityId: "",
  branchId: "",
  departmentId: "",
  designationId: "",
  jobGradeId: null,
  workLocationId: "",
  employmentTypeId: "",
  employeeCategoryId: null,
  reportingManagerId: null,
  joiningDate: "",
  status: "ACTIVE",
  probationStatus: "NOT_APPLICABLE",
  probationEndDate: null,
  confirmationDate: null,
};
export const emptyAddress: Address = {
  type: "CURRENT",
  line1: "",
  line2: "",
  city: "",
  state: "",
  postalCode: "",
  country: "IN",
};
