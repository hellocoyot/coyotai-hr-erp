import type { components } from '../../api/schema'

export type AnnouncementView = components['schemas']['AnnouncementView']
export type AnnouncementScope = AnnouncementView['scopeType']

export const ANNOUNCEMENT_SCOPES: AnnouncementScope[] = ['COMPANY', 'LEGAL_ENTITY', 'BRANCH', 'DEPARTMENT']

export type AnnouncementFormValues = {
  title: string
  body: string
  scopeType: AnnouncementScope
  scopeId: string
  expiresOn: string
  alsoEmail: boolean
}

export const blankAnnouncement = (): AnnouncementFormValues => ({ title: '', body: '', scopeType: 'COMPANY', scopeId: '', expiresOn: '', alsoEmail: false })

export const fromAnnouncement = (a: AnnouncementView): AnnouncementFormValues => ({
  title: a.title,
  body: a.body,
  scopeType: a.scopeType,
  scopeId: a.scopeId ?? '',
  expiresOn: a.expiresOn ?? '',
  alsoEmail: false,
})

/** The first problem with the typed values, as a translation key, or null. The server checks everything again. */
export function announcementProblem(v: AnnouncementFormValues, today: string): string | null {
  if (!v.title.trim() || v.title.trim().length > 200) return 'me.announcements.errors.title'
  if (!v.body.trim() || v.body.trim().length > 4000) return 'me.announcements.errors.body'
  if (v.scopeType !== 'COMPANY' && !v.scopeId) return 'me.announcements.errors.scope'
  if (v.expiresOn && v.expiresOn < today) return 'me.announcements.errors.expires'
  return null
}

/** The fields to send; a company-wide announcement has no target, and no end date means it stays up. */
export function announcementFields(v: AnnouncementFormValues, adding: boolean): Record<string, string> {
  const out: Record<string, string> = { title: v.title.trim(), body: v.body.trim(), scopeType: v.scopeType }
  if (v.scopeType !== 'COMPANY') out.scopeId = v.scopeId
  if (v.expiresOn) out.expiresOn = v.expiresOn
  if (adding) out.alsoEmail = String(v.alsoEmail)
  return out
}
