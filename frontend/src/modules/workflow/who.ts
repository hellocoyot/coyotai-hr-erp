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

/** The badge look for a request's status. */
export const STATUS_STYLE: Record<string, 'default' | 'secondary' | 'destructive' | 'outline'> = {
  PENDING: 'secondary',
  APPROVED: 'default',
  REJECTED: 'destructive',
  SENT_BACK: 'outline',
  CANCELLED: 'outline',
}
