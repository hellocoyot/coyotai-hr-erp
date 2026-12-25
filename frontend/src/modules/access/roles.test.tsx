/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import en from '../../i18n/en.json'
import '../../i18n'
import { ALL_PERMISSIONS, PERMISSION_GROUPS, READY_MADE_ONLY, withoutPermission, withPermission } from './permissions'
import { Roles } from './Roles'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

test('every permission of the server can be chosen for an own role, or is kept for the ready-made roles', () => {
  const source = readFileSync('../backend/src/main/java/ai/coyot/hr/tenancy/application/Permission.java', 'utf8')
  const server = [...source.matchAll(/^ {4}[A-Z_]+\("([a-z_.]+)", (true|false)\)/gm)].map(([, code, wide]) => ({ code, wide: wide === 'true' }))
  expect(server.length).toBeGreaterThan(25)
  expect([...ALL_PERMISSIONS.map((p) => p.code), ...READY_MADE_ONLY].sort()).toEqual(server.map((p) => p.code).sort())
  // "Works only when the role covers the whole company" stands beside the right ones.
  expect(ALL_PERMISSIONS.filter((p) => p.wide).map((p) => p.code).sort()).toEqual(
    server.filter((p) => p.wide && !READY_MADE_ONLY.includes(p.code)).map((p) => p.code).sort(),
  )
})

test('every permission and group has a name', () => {
  expect(Object.keys(en.access.permission).sort()).toEqual(ALL_PERMISSIONS.map((p) => p.code.replace('.', '_')).sort())
  expect(Object.keys(en.access.group).sort()).toEqual(PERMISSION_GROUPS.map((g) => g.key).sort())
})

test('a choice brings what it needs, and what depends on it goes with it', () => {
  expect(withPermission([], 'attendance.lock').sort()).toEqual(['attendance.lock', 'attendance.setup', 'employee.view', 'organization.view'])
  expect(withPermission(['audit.view'], 'audit.view')).toEqual(['audit.view'])
  expect(withoutPermission(['organization.view', 'employee.view', 'attendance.view', 'attendance.manage', 'audit.view'], 'employee.view')).toEqual([
    'organization.view',
    'audit.view',
  ])
})

/** Shows the Roles page of a company with these modules and one own role, and remembers what is saved. */
function show(modules: string[], permissions: string[]) {
  const saved: unknown[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      if (request.method !== 'GET') {
        saved.push(await request.clone().json())
        return new Response(null, { status: 204 })
      }
      return new URL(request.url).pathname === '/api/v1/access/roles'
        ? Response.json({ items: [{ id: 'r1', version: 3, active: true, name: 'Clerk', permissions }] })
        : Response.json({ activeCompanyId: 'c1', companies: [], permissions: ['roles.manage'], modules, companyAdmin: true })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <Roles />
    </QueryClientProvider>,
  )
  return saved
}

test('ticking a choice ticks what it needs, and the role is saved with both', async () => {
  const saved = show(['attendance', 'documents', 'letters', 'leave', 'policies', 'self_service'], ['audit.view'])
  const role = (await screen.findByRole('heading', { name: 'Clerk' })).closest('li')!
  expect(role.textContent).toContain('Users and access: See the audit log')
  fireEvent.click(within(role).getByRole('button', { name: 'Change' }))
  const attendance = within(screen.getByRole('group', { name: 'Attendance' }))
  fireEvent.click(attendance.getByLabelText('See attendance and punches'))
  expect((screen.getByLabelText('See employees') as HTMLInputElement).checked).toBe(true)
  expect(screen.queryByLabelText(/salary/)).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(saved).toEqual([{ name: 'Clerk', version: 3, permissions: ['employee.view', 'attendance.view', 'organization.view', 'audit.view'] }]))
})

test('choices of a module that is off are hidden but stay in the role', async () => {
  const saved = show(['letters'], ['audit.view', 'leave.setup'])
  fireEvent.click(await screen.findByRole('button', { name: 'Change' }))
  expect(screen.queryByRole('group', { name: 'Leave' })).toBeNull()
  expect(screen.queryByRole('group', { name: 'Attendance' })).toBeNull()
  fireEvent.click(screen.getByLabelText('See the audit log'))
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(saved).toEqual([{ name: 'Clerk', version: 3, permissions: ['leave.setup'] }]))
})
