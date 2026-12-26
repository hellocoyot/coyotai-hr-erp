import type { TFunction } from 'i18next'
import type { components } from '../../api/schema'

type Step = components['schemas']['ApprovalStep']

/** Who is asked to decide a step, in words. */
export function approverText(t: TFunction, step: Step): string {
  if (step.assigneeName) return step.assigneeName
  if (step.builtin) return t(`access.builtin.${step.builtin}`)
  if (step.roleName) return step.roleName
  if (step.anyAdmin) return t('approvals.anyAdmin')
  return t('approvals.nobody')
}

/**
 * Why a step went to the Company admins, in words. The server writes a code such as "manager.missing", or
 * "role.empty:b:HR_MANAGER" (a ready-made role) / "role.empty:c:Some role" (the company's own role) when no one except
 * the requester holds the role the step was meant for. "role.elsewhere:…": people hold it, but only for other parts of
 * the company.
 */
export function resolveText(t: TFunction, note: string): string {
  const [code, kind, ...rest] = note.split(':')
  if ((code === 'role.empty' || code === 'role.elsewhere') && kind && rest.length > 0) {
    const name = rest.join(':')
    return t(code === 'role.empty' ? 'approvals.resolve.roleEmpty' : 'approvals.resolve.roleElsewhere', { role: kind === 'b' ? t(`access.builtin.${name}`, name) : name })
  }
  return t(`approvals.resolve.${note}`, note)
}

/** The badge look for a request's status. */
export const STATUS_STYLE: Record<string, 'success' | 'warning' | 'info' | 'destructive' | 'outline'> = {
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'destructive',
  SENT_BACK: 'info',
  CANCELLED: 'outline',
}
