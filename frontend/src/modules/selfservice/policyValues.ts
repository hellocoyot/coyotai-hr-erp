import type { components } from '../../api/schema'

export type PolicyView = components['schemas']['PolicyView']
export type PolicyScope = PolicyView['scopeType']

export const SCOPES: PolicyScope[] = ['COMPANY', 'LEGAL_ENTITY', 'BRANCH', 'DEPARTMENT']

export type PolicyFormValues = { title: string; note: string; scopeType: PolicyScope; scopeId: string }

export const blankPolicy = (): PolicyFormValues => ({ title: '', note: '', scopeType: 'COMPANY', scopeId: '' })

export const fromPolicy = (p: PolicyView): PolicyFormValues => ({ title: p.title, note: p.note ?? '', scopeType: p.scopeType, scopeId: p.scopeId ?? '' })

/** The first problem with the typed values, as a translation key, or null. The server checks everything again. */
export function policyProblem(v: PolicyFormValues): string | null {
  if (!v.title.trim() || v.title.trim().length > 200) return 'me.policies.errors.title'
  if (v.note.trim().length > 500) return 'me.policies.errors.note'
  if (v.scopeType !== 'COMPANY' && !v.scopeId) return 'me.policies.errors.scope'
  return null
}

/** The fields to send; a company-wide policy has no target. */
export function policyFields(v: PolicyFormValues): Record<string, string> {
  const out: Record<string, string> = { title: v.title.trim(), scopeType: v.scopeType }
  if (v.note.trim()) out.note = v.note.trim()
  if (v.scopeType !== 'COMPANY') out.scopeId = v.scopeId
  return out
}
