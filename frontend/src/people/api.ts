import { useQuery } from "@tanstack/react-query";
import { api, writeApi } from "../api";
import {
  masterKinds,
  type Masters,
  type Master,
  type Employee,
  type Registration,
  type Personal,
} from "./types";
export const base = (tenant: string) => `/api/v1/tenant/${tenant}`;
export const employeeBase = (tenant: string) => `${base(tenant)}/employees`;
export function useMasters(tenant: string, enabled = true) {
  return useQuery({
    queryKey: ["masters", tenant],
    enabled,
    queryFn: async () => {
      const values = await Promise.all(
        masterKinds.map((kind) =>
          api<Master[]>(
            `${base(tenant)}/organization/masters/${kind}?activeOnly=true`,
          ),
        ),
      );
      return Object.fromEntries(
        masterKinds.map((kind, index) => [kind, values[index]]),
      ) as Masters;
    },
  });
}
export const createEmployee = (
  tenant: string,
  body: Omit<Registration, "personal"> & { personal: Personal | null },
) => writeApi<Employee>(employeeBase(tenant), body);
export function formatDate(value: string | null) {
  if (
    value &&
    (!/^\d{4}-\d{2}-\d{2}$/.test(value) ||
      Number.isNaN(new Date(`${value}T00:00:00Z`).getTime()))
  )
    return "Date unavailable";
  return value
    ? new Intl.DateTimeFormat(undefined, {
        day: "2-digit",
        month: "short",
        year: "numeric",
        timeZone: "UTC",
      }).format(new Date(`${value}T00:00:00Z`))
    : "—";
}
