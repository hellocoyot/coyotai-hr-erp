import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import App from '../App'
import '../i18n'
import { ExportButton } from '../modules/dataio/ExportButton'
import { ModuleChecklist } from '../modules/platform/ModuleChecklist'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const ALL = ['dashboard', 'employees', 'attendance', 'leave', 'documents', 'policies', 'letters', 'reports', 'self_service']
const PERMISSIONS = ['organization.view', 'employee.view', 'employee.documents_view', 'attendance.view', 'attendance.setup', 'leave.view', 'letters.generate', 'letters.templates_manage']

/** The Home page has a second list of links, the shortcuts. */
const MENU = 'Main menu'

const without = (...off: string[]) => ALL.filter((code) => !off.includes(code))

/** The whole app for someone with every permission used here and an employee record; the paths asked for are kept. */
function open(path: string, modules: string[], permissions = PERMISSIONS) {
  const asked: string[] = []
  const replies: Record<string, unknown> = {
    '/api/v1/system/info': { name: 'Jolimate', version: '0.0.1' },
    '/api/v1/auth/me': { email: 'a@example.test', fullName: 'Asha Nair', platformAdmin: false, platformSupport: false },
    '/api/v1/auth/me/sign-ins': [],
    '/api/v1/companies/mine': { activeId: 'c1', companies: [{ id: 'c1', name: 'Sample Clinic' }], permissions, modules },
    '/api/v1/employees/me': { id: 'e1', name: 'Asha Nair' },
    '/api/v1/employees/team': [],
    '/api/v1/employees/e1': { id: 'e1', name: 'Asha Nair', employeeNumber: 'TST-1', gender: 'FEMALE', own: false, canEdit: false, hasLogin: false, customValues: {} },
    '/api/v1/custom-fields': [],
  }
  vi.stubGlobal('fetch', vi.fn(async (request: Request) => {
    const { pathname } = new URL(request.url)
    asked.push(pathname)
    return pathname in replies ? Response.json(replies[pathname]) : new Response(null, { status: 404 })
  }))
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

/** The addresses in the menu, once the parts that need the employee record are there. */
async function menu() {
  const nav = await screen.findByRole('navigation', { name: MENU })
  await within(nav).findByRole('link', { name: 'My requests' })
  return within(nav).getAllByRole('link').map((a) => a.getAttribute('href'))
}

const SCREENS: [string, string[]][] = [
  ['dashboard', ['/people/dashboard']],
  ['attendance', ['/people/punches', '/people/attendance', '/people/extra-work', '/me/punch', '/me/attendance', '/me/extra-work']],
  ['leave', ['/people/leave', '/me/leave']],
  ['documents', ['/me/documents']],
  ['letters', ['/people/letters', '/me/letters']],
  ['policies', ['/me/policies']],
  ['reports', ['/reports']],
  ['self_service', ['/me/profile', '/me/documents', '/me/letters', '/me/policies', '/me/announcements', '/me/attendance', '/me/leave', '/me/time']],
]

test('with every module on, every screen is in the menu', async () => {
  open('/', ALL)
  const shown = await menu()
  for (const [, screens] of SCREENS) expect(shown).toEqual(expect.arrayContaining(screens))
})

test('the menu is in sections, in a fixed order', async () => {
  open('/', ALL)
  await menu()
  const sections = Array.from(screen.getByRole('navigation', { name: MENU }).children).map((section) => [
    section.querySelector('p')?.textContent ?? '',
    ...within(section as HTMLElement).getAllByRole('link').map((a) => a.textContent),
  ])
  expect(sections).toEqual([
    ['', 'Home', 'Approvals'],
    ['People', 'HR dashboard', 'Employees', 'Letters'],
    ['Time and attendance', 'Attendance', 'Extra work', 'Punches', 'Leave'],
    ['Administration', 'Reports', 'Setup'],
    ['Me', 'My profile', 'Punch in and out', 'My attendance', 'My extra work', 'My leave', 'Holidays and time', 'My requests', 'My documents', 'My letters', 'Policies', 'Announcements'],
  ])
})

test.each(SCREENS)('with %s off, only its screens leave the menu', async (module, screens) => {
  open('/', ALL)
  const before = await menu()
  cleanup()
  open('/', without(module))
  expect(await menu()).toEqual(before.filter((href) => !screens.includes(href!)))
})

test.each([['/approvals/r1', 'Approvals'], ['/me/requests/r1', 'My requests'], ['/people/employees/e1', 'Employees']])('the menu keeps its mark while one thing is open (%s)', async (path, name) => {
  open(path, ALL)
  // An open request lies over the page and hides the menu from screen readers, so the search includes hidden parts.
  const nav = await screen.findByRole('navigation', { name: MENU, hidden: true })
  await waitFor(() => expect(within(nav).getByRole('link', { current: 'page', hidden: true }).textContent).toBe(name))
})

test('holidays stay while attendance or leave is on', async () => {
  open('/', without('attendance'))
  expect(await menu()).toContain('/me/time')
  cleanup()
  open('/', without('attendance', 'leave'))
  expect(await menu()).not.toContain('/me/time')
})

test('Setup leaves the menu when nothing in it is left for the person', async () => {
  open('/', ALL, ['letters.templates_manage'])
  expect(await menu()).toContain('/setup')
  cleanup()
  open('/', without('letters'), ['letters.templates_manage'])
  expect(await menu()).not.toContain('/setup')
})

test.each(SCREENS)('with %s off, its addresses open the Home page and ask the server for nothing', async (module, screens) => {
  for (const path of screens) {
    const asked = open(path, without(module))
    expect(await screen.findByRole('heading', { name: 'Welcome, Asha Nair' })).toBeDefined()
    expect(asked.filter((p) => /punches|leave-requests|\/me\/(attendance|corrections|leave|time|documents|letters|change)|dashboard|\/reports|policies|announcements|\/letters/.test(p))).toEqual([])
    cleanup()
  }
})

test('the profile keeps only the tabs of modules that are on', async () => {
  open('/people/employees/e1', ALL)
  expect(await screen.findByRole('tab', { name: 'Documents' })).toBeDefined()
  expect(screen.getByRole('tab', { name: 'Letters' })).toBeDefined()
  cleanup()
  open('/people/employees/e1?tab=documents', without('documents', 'letters'))
  expect((await screen.findByRole('tab', { name: 'Personal' })).getAttribute('aria-selected')).toBe('true')
  expect(screen.queryByRole('tab', { name: 'Documents' })).toBeNull()
  expect(screen.queryByRole('tab', { name: 'Letters' })).toBeNull()
})

test('the Export button goes together with Reports', async () => {
  const show = (modules: string[]) => {
    vi.stubGlobal('fetch', vi.fn(async () => Response.json({ activeId: 'c1', companies: [], permissions: ['employee.view'], modules })))
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <ExportButton report="employees" permission="employee.view" />
      </QueryClientProvider>,
    )
    return client
  }
  show(ALL)
  expect(await screen.findByRole('link', { name: 'Export to Excel' })).toBeDefined()
  cleanup()
  const client = show(without('reports'))
  await vi.waitFor(() => expect(client.getQueryData(['companies'])).toBeDefined())
  expect(screen.queryByRole('link', { name: 'Export to Excel' })).toBeNull()
})

test('Employees is ticked and cannot be switched off', () => {
  render(<ModuleChecklist codes={['employees', 'letters']} selected={new Set()} onChange={() => {}} />)
  const employees = screen.getByRole<HTMLInputElement>('checkbox', { name: 'Employees (always on)' })
  expect([employees.checked, employees.disabled]).toEqual([true, true])
  const letters = screen.getByRole<HTMLInputElement>('checkbox', { name: 'HR letters' })
  expect([letters.checked, letters.disabled]).toEqual([false, false])
})
