import { meets, type ModuleNeed } from '../../app/moduleNeeds'

export type PermissionInfo = {
  code: string
  /** Counts only when the role is given for the whole company, not for some branches or departments. */
  wide?: boolean
  /** Without these the screens it opens would be empty or closed, so they are ticked with it. */
  needs?: string[]
  /** The modules that must be on for it to do anything. */
  modules?: ModuleNeed
}

/**
 * What a company's own role may include, in the groups shown on the form. The names are in the translations under
 * `access.permission`. A test compares this list with the server's, so a new permission cannot be forgotten here.
 */
export const PERMISSION_GROUPS: { key: string; permissions: PermissionInfo[] }[] = [
  {
    key: 'employees',
    permissions: [
      { code: 'employee.view', needs: ['organization.view'] },
      { code: 'employee.create', wide: true, needs: ['employee.view'] },
      { code: 'employee.edit', needs: ['employee.view'] },
      { code: 'employee.history_view', needs: ['employee.view'] },
      { code: 'employee.records_manage', needs: ['employee.view'] },
    ],
  },
  {
    key: 'documents',
    permissions: [
      { code: 'employee.documents_view', needs: ['employee.view'], modules: ['documents'] },
      { code: 'employee.documents_manage', needs: ['employee.documents_view'], modules: ['documents'] },
      { code: 'employee.documents_verify', needs: ['employee.documents_view'], modules: ['documents'] },
      { code: 'employee.documents_confidential', needs: ['employee.documents_view'], modules: ['documents'] },
      { code: 'documents.types_manage', wide: true, needs: ['organization.view'], modules: ['documents'] },
    ],
  },
  {
    key: 'letters',
    permissions: [
      { code: 'letters.generate', wide: true, needs: ['employee.view'], modules: ['letters'] },
      { code: 'letters.templates_manage', wide: true, needs: ['organization.view'], modules: ['letters'] },
      { code: 'policies.manage', wide: true, needs: ['organization.view'], modules: ['policies'] },
      { code: 'announcements.manage', wide: true, needs: ['organization.view'], modules: ['self_service'] },
    ],
  },
  {
    key: 'attendance',
    permissions: [
      { code: 'attendance.view', needs: ['employee.view'], modules: ['attendance'] },
      { code: 'attendance.manage', needs: ['attendance.view'], modules: ['attendance'] },
      { code: 'attendance.assign', needs: ['employee.view'], modules: ['attendance'] },
      // Holidays stay open while either of the two modules is on.
      { code: 'attendance.setup', wide: true, needs: ['employee.view'], modules: [['attendance', 'leave']] },
      { code: 'attendance.lock', wide: true, needs: ['attendance.setup'], modules: ['attendance'] },
    ],
  },
  {
    key: 'leave',
    permissions: [
      { code: 'leave.view', needs: ['employee.view'], modules: ['leave'] },
      { code: 'leave.manage', needs: ['leave.view'], modules: ['leave'] },
      { code: 'leave.setup', wide: true, needs: ['employee.view'], modules: ['leave'] },
    ],
  },
  {
    key: 'company',
    permissions: [
      { code: 'organization.view' },
      { code: 'organization.edit', wide: true, needs: ['organization.view'] },
      { code: 'customfields.manage', wide: true },
      { code: 'notifications.manage', wide: true },
      { code: 'workflow.manage', wide: true },
    ],
  },
  {
    key: 'users',
    permissions: [
      { code: 'members.view', wide: true },
      { code: 'members.manage', wide: true, needs: ['members.view'] },
      { code: 'audit.view', wide: true },
    ],
  },
]

/** Kept for the ready-made roles: giving roles, and ID numbers, bank accounts and salary. The server refuses them too. */
export const READY_MADE_ONLY = ['roles.manage', 'employee.view_sensitive']

export const ALL_PERMISSIONS = PERMISSION_GROUPS.flatMap((group) => group.permissions)

/** The groups with something to choose for a company with these modules. */
export const permissionGroupsFor = (modules: string[]) =>
  PERMISSION_GROUPS.map((group) => ({ ...group, permissions: group.permissions.filter((p) => meets(p.modules, modules)) })).filter(
    (group) => group.permissions.length > 0,
  )

const needsOf = (code: string) => ALL_PERMISSIONS.find((p) => p.code === code)?.needs ?? []

/** Ticks one, with everything it needs. */
export function withPermission(chosen: string[], code: string): string[] {
  return needsOf(code).reduce(withPermission, chosen.includes(code) ? chosen : [...chosen, code])
}

/** Unticks one, with everything that cannot work without it. */
export function withoutPermission(chosen: string[], code: string): string[] {
  return ALL_PERMISSIONS.filter((p) => p.needs?.includes(code) && chosen.includes(p.code)).reduce(
    (left, p) => withoutPermission(left, p.code),
    chosen.filter((c) => c !== code),
  )
}
