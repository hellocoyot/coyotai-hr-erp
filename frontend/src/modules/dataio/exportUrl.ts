/** The address that downloads a report as an Excel file. Filters are sent by name; empty ones are left out. */
export function exportUrl(report: string, filters: Record<string, string> = {}): string {
  const query = new URLSearchParams({ format: 'xlsx' })
  for (const [name, value] of Object.entries(filters)) if (value) query.set(`f.${name}`, value)
  return `/api/v1/reports/${report}/export?${query.toString()}`
}
