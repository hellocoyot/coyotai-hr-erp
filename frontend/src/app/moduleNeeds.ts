/** Modules that must be on: every entry, and for a list inside it at least one of them. */
export type ModuleNeed = (string | string[])[]

export const meets = (need: ModuleNeed | undefined, on: string[]) =>
  (need ?? []).every((one) => (Array.isArray(one) ? one.some((code) => on.includes(code)) : on.includes(one)))

/**
 * What each screen needs, by address. A screen that is not listed is always on. The server has the same list
 * (`ModulePaths`), and docs/specs/0.9-module-switches.md explains it.
 */
export const screenNeeds: Record<string, ModuleNeed> = {
  '/reports': ['reports'],
  '/people/dashboard': ['dashboard'],
  '/people/punches': ['attendance'],
  '/people/attendance': ['attendance'],
  '/people/extra-work': ['attendance'],
  '/people/leave': ['leave'],
  '/people/letters': ['letters'],
  '/me/profile': ['self_service'],
  '/me/documents': ['documents', 'self_service'],
  '/me/letters': ['letters', 'self_service'],
  '/me/policies': ['policies', 'self_service'],
  '/me/announcements': ['self_service'],
  '/me/punch': ['attendance'], // punching works without self-service
  '/me/attendance': ['attendance', 'self_service'],
  '/me/extra-work': ['attendance'], // so does answering a request: without it the extra hours would not count
  '/me/leave': ['leave', 'self_service'],
  '/me/time': [['attendance', 'leave'], 'self_service'],
  '/setup/shifts': ['attendance'],
  '/setup/holidays': [['attendance', 'leave']],
  '/setup/punch-rules': ['attendance'],
  '/setup/attendance-rules': ['attendance'],
  '/setup/leave-types': ['leave'],
  '/setup/leave-policies': ['leave'],
  '/setup/document-types': ['documents'],
  '/setup/policies': ['policies'],
  '/setup/announcements': ['self_service'],
  '/setup/letter-templates': ['letters'],
  '/setup/letter-signing': ['letters'],
}
