export const BUILTIN_ROLES = ['COMPANY_ADMIN', 'HR_MANAGER', 'HR_EXECUTIVE', 'PAYROLL_ADMIN', 'FINANCE'] as const
export const SCOPES = ['COMPANY', 'BRANCHES', 'LEGAL_ENTITIES', 'DEPARTMENTS'] as const

export type Scope = (typeof SCOPES)[number]
