import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { PunchesPage } from './PunchesPage'
import { PunchPage } from './PunchPage'
import { PunchRulesSetup } from './PunchRulesSetup'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Call = { method: string; path: string; body: unknown }

/** Renders a page with the server's answers replaced and remembers what the page sent. Not listed means "not found". */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      const body = request.method === 'GET' ? undefined : await request.clone().json().catch(() => undefined)
      calls.push({ method: request.method, path: url.pathname, body })
      const reply = replies[`${request.method} ${url.pathname}`] ?? (request.method === 'GET' ? replies[url.pathname] : undefined)
      if (reply === undefined) return new Response(null, { status: 404 })
      if (reply instanceof Response) return reply
      return Response.json(reply, { status: request.method === 'POST' ? 201 : 200 })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return calls
}

const punch = (over: Record<string, unknown>) => ({
  id: 'p1', employeeId: 'e1', employeeNumber: 'TST-00001', employeeName: 'Asha Nair', kind: 'IN', punchedAt: '2026-12-22T03:35:00Z',
  businessDate: '2026-12-22', source: 'PHONE', branchName: 'Kochi', timeZone: 'Asia/Kolkata', cancelled: false, ...over,
})

const day = (over: Record<string, unknown> = {}) => ({
  now: '2026-12-22T03:40:00Z', date: '2026-12-22', timeZone: 'Asia/Kolkata', branchName: 'Kochi', gpsRequired: false, radiusMetres: 100, punches: [], ...over,
})

const settings = { '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H24' } }

test('the punch page shows the branch clock, today\'s punches and offers the next punch', async () => {
  show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ punches: [punch({}), punch({ id: 'p2', kind: 'OUT', punchedAt: '2026-12-22T03:38:00Z', cancelled: true, cancelReason: 'Wrong person' })] }),
    '/api/v1/me/punches': [],
  })
  expect(await screen.findByText('Kochi', { exact: false })).toBeDefined()
  // 03:35 UTC is 09:05 in Kolkata; the cancelled one is marked and keeps its reason.
  expect(within(screen.getByRole('list')).getByText('09:05')).toBeDefined()
  expect(screen.getByText('Cancelled')).toBeDefined()
  expect(screen.getByText('Cancelled because: Wrong person')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Punch in' })).toBeDefined()
  expect(screen.getByRole('button', { name: 'Punch out' })).toBeDefined()
  // The big clock is the server's time in the branch's zone, ticking from there (09:10 at the start).
  expect(screen.getByLabelText('Time now').textContent).toMatch(/^09:(09|10|11):\d\d$/)
})

test('earlier days show first in and last out, and open to each punch with the latest on top', async () => {
  show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ punches: [punch({})] }),
    '/api/v1/me/punches': [
      punch({}),
      punch({ id: 'b1', businessDate: '2026-12-19', punchedAt: '2026-12-19T03:30:00Z', cancelled: true, cancelReason: 'Wrong person' }),
      punch({ id: 'a1', businessDate: '2026-12-21', punchedAt: '2026-12-21T03:30:00Z' }),
      punch({ id: 'a2', kind: 'OUT', businessDate: '2026-12-21', punchedAt: '2026-12-21T12:30:00Z', source: 'HR', reason: 'Phone died' }),
    ],
  })
  expect(await screen.findByText('Punched in at 09:05')).toBeDefined()
  const [monday, saturday, ...others] = await screen.findAllByRole('group')
  expect(others).toEqual([])
  expect(monday.textContent).toContain('21/12/2026')
  expect(monday.textContent).toContain('09:00 → 18:00 · 2 punches')
  expect(within(monday).getAllByRole('listitem').map((li) => li.textContent)).toEqual(['Out18:00Added by HRReason: Phone died', 'In09:00Phone'])
  // A cancelled punch is listed with its reason but does not count.
  expect(saturday.textContent).toContain('– → – · 0 punches')
  expect(within(saturday).getByText('Cancelled because: Wrong person')).toBeDefined()
})

test('a long day shows the latest punches first and the rest on request', async () => {
  const many = Array.from({ length: 9 }, (_, i) => punch({ id: `p${i}`, kind: i % 2 ? 'OUT' : 'IN', punchedAt: `2026-12-22T03:3${i}:00Z` }))
  show(<PunchPage />, { ...settings, '/api/v1/me/punches/today': day({ punches: many }), '/api/v1/me/punches': many })
  const times = () => screen.getAllByRole('listitem').map((li) => li.textContent?.match(/\d\d:\d\d/)?.[0])
  await screen.findByText('Punched in at 09:08')
  expect(times()).toEqual(['09:08', '09:07', '09:06', '09:05', '09:04', '09:03'])
  fireEvent.click(screen.getByRole('button', { name: 'Show all 9 punches' }))
  expect(times()).toHaveLength(9)
  expect(times().at(-1)).toBe('09:00')
})

test('punching in sends only the kind when the branch asks for no location, and a repeat is warned about', async () => {
  const calls = show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ punches: [punch({})] }),
    '/api/v1/me/punches': [],
    'POST /api/v1/me/punches': { punch: punch({ id: 'p3' }), warning: 'punch.already-in', warningAt: '2026-12-22T03:35:00Z' },
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Punch in' }))
  expect(await screen.findByText('You already punched in at 09:05. Both punches are kept.')).toBeDefined()
  expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ kind: 'IN' })
})

test('a branch that checks the location gets the phone\'s place with the punch', async () => {
  vi.stubGlobal('navigator', {
    ...navigator,
    geolocation: { getCurrentPosition: (ok: (p: unknown) => void) => ok({ coords: { latitude: 9.9312, longitude: 76.2673, accuracy: 8 } }) },
  })
  const calls = show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ gpsRequired: true }),
    '/api/v1/me/punches': [],
    'POST /api/v1/me/punches': { punch: punch({ id: 'p3', distanceMetres: 12 }) },
  })
  expect(await screen.findByText(/within 100 m of the branch/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Punch in' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'POST')).toBe(true))
  expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ kind: 'IN', latitude: 9.9312, longitude: 76.2673, accuracyMetres: 8 })
})

test('a phone that refuses to share its location is told why and nothing is sent', async () => {
  vi.stubGlobal('navigator', {
    ...navigator,
    geolocation: { getCurrentPosition: (_ok: unknown, fail: (e: { code: number }) => void) => fail({ code: 1 }) },
  })
  const calls = show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ gpsRequired: true }),
    '/api/v1/me/punches': [],
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Punch out' }))
  expect(await screen.findByText(/Location access is blocked/)).toBeDefined()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
})

test('the server\'s refusal is shown in plain words', async () => {
  show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ gpsRequired: true }),
    '/api/v1/me/punches': [],
    'POST /api/v1/me/punches': new Response(JSON.stringify({ code: 'punch.outside-area' }), { status: 400, headers: { 'Content-Type': 'application/json' } }),
  })
  vi.stubGlobal('navigator', {
    ...navigator,
    geolocation: { getCurrentPosition: (ok: (p: unknown) => void) => ok({ coords: { latitude: 10.9, longitude: 76.2, accuracy: 5 } }) },
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Punch in' }))
  expect(await screen.findByText('You are too far from the branch to punch. Move closer and try again.')).toBeDefined()
})

test('a person who cannot punch sees why and no punch buttons', async () => {
  show(<PunchPage />, {
    ...settings,
    '/api/v1/me/punches/today': day({ timeZone: undefined, branchName: undefined, blocked: 'punch.no-branch' }),
  })
  expect(await screen.findByText('You cannot punch now')).toBeDefined()
  expect(screen.getByText(/no job or branch for this person/)).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Punch in' })).toBeNull()
})

const hrReplies = (canManage: boolean) => ({
  ...settings,
  '/api/v1/companies/mine': { permissions: ['attendance.view', ...(canManage ? ['attendance.manage'] : [])], companies: [], modules: ['attendance', 'reports'] },
  '/api/v1/punches': {
    canManage,
    total: 2,
    items: [
      punch({ id: 'a' }),
      punch({ id: 'b', employeeName: 'Ravi Menon', employeeNumber: 'TST-00002', kind: 'OUT', cancelled: true, cancelReason: 'Wrong day', source: 'HR', reason: 'Phone died', distanceMetres: 12 }),
    ],
  },
})

test('HR sees each punch with its source, reason and cancellation, and may cancel only with the right', async () => {
  show(<PunchesPage />, hrReplies(true))
  expect(await screen.findByText('Ravi Menon')).toBeDefined()
  expect(screen.getByText('2 punches')).toBeDefined()
  expect(screen.getByText('Reason: Phone died')).toBeDefined()
  expect(screen.getByText('Cancelled because: Wrong day')).toBeDefined()
  expect(screen.getByText(/Added by HR · Kochi · 12 m from the branch/)).toBeDefined()
  // Only the punch that still counts can be cancelled.
  expect(screen.getAllByRole('button', { name: 'Cancel punch' })).toHaveLength(1)
  expect(screen.getByRole('button', { name: 'Add a punch' })).toBeDefined()
  cleanup()
  show(<PunchesPage />, hrReplies(false))
  expect(await screen.findByText('Ravi Menon')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Cancel punch' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Add a punch' })).toBeNull()
})

/** What the employee search answers when HR may see employees. */
const people = { items: [{ id: 'e2', name: 'Ravi Menon', employeeNumber: 'TST-00002', status: 'ACTIVE' }], total: 1 }

test('the Excel file has only the person chosen on the page', async () => {
  const replies = hrReplies(false)
  show(<PunchesPage />, { ...replies, '/api/v1/companies/mine': { ...replies['/api/v1/companies/mine'], permissions: ['attendance.view', 'employee.view'] }, '/api/v1/employees': people })
  const file = () => new URL(screen.getByRole('link', { name: 'Export to Excel' }).getAttribute('href')!, 'http://localhost')
  await screen.findByRole('link', { name: 'Export to Excel' })
  expect(file().pathname).toBe('/api/v1/reports/punches/export')
  expect(file().searchParams.has('f.employee')).toBe(false)
  fireEvent.click(screen.getByRole('combobox', { name: 'Person' }))
  fireEvent.click(await screen.findByRole('option', { name: /Ravi Menon/ }))
  expect(file().searchParams.get('f.employee')).toBe('e2')
  fireEvent.click(screen.getByRole('button', { name: 'Clear Person' }))
  expect(file().searchParams.has('f.employee')).toBe(false)
})

test('cancelling asks for a reason first and sends it', async () => {
  const calls = show(<PunchesPage />, { ...hrReplies(true), 'POST /api/v1/punches/a/cancel': {} })
  fireEvent.click(await screen.findByRole('button', { name: 'Cancel punch' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Cancel this punch' }))
  expect(await screen.findByText('Give a reason of at least 3 characters.')).toBeDefined()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
  fireEvent.change(screen.getByLabelText('Reason *'), { target: { value: 'Entered by mistake' } })
  fireEvent.click(screen.getByRole('button', { name: 'Cancel this punch' }))
  await waitFor(() => expect(calls.find((c) => c.method === 'POST')?.path).toBe('/api/v1/punches/a/cancel'))
  expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ reason: 'Entered by mistake' })
})

test('a range of more than 31 days is not sent', async () => {
  const calls = show(<PunchesPage />, hrReplies(true))
  await screen.findByText('Ravi Menon')
  const before = calls.filter((c) => c.path === '/api/v1/punches').length
  fireEvent.change(screen.getByLabelText('From day'), { target: { value: '2026-01-01' } })
  expect(await screen.findByText('Choose at most 31 days, with the first day before the last.')).toBeDefined()
  expect(calls.filter((c) => c.path === '/api/v1/punches').length).toBe(before)
})

test('the setup page shows each branch\'s rule and keeps GPS off for a branch with no map point', async () => {
  show(<PunchRulesSetup />, {
    '/api/v1/punch-rules': [
      { locationId: 'b1', name: 'Kochi', active: true, hasPlace: true, radiusMetres: 100, gpsRequired: true, computerAllowed: true, officeNetworks: '203.0.113.0/24', version: 1 },
      { locationId: 'b2', name: 'Pune', active: true, hasPlace: false, radiusMetres: 100, gpsRequired: false, computerAllowed: false, officeNetworks: '', version: 0 },
    ],
    '/api/v1/punch-exemptions': [{ employeeId: 'e1', name: 'Asha Nair', number: 'TST-00001' }],
  })
  expect(await screen.findByText('Kochi')).toBeDefined()
  const boxes = screen.getAllByRole('checkbox') as HTMLInputElement[]
  // Kochi: GPS on, computers on. Pune: GPS off and not offered (no map point), computers off.
  expect(boxes.map((b) => b.checked)).toEqual([true, true, false, false])
  expect(boxes[2].disabled).toBe(true)
  expect(screen.getByText(/has no map point yet/)).toBeDefined()
  expect((screen.getByDisplayValue('203.0.113.0/24') as HTMLTextAreaElement).value).toBe('203.0.113.0/24')
  expect(await screen.findByText('Asha Nair')).toBeDefined()
})

test('saving a rule sends all three settings', async () => {
  const calls = show(<PunchRulesSetup />, {
    '/api/v1/punch-rules': [{ locationId: 'b1', name: 'Kochi', active: true, hasPlace: true, radiusMetres: 100, gpsRequired: false, computerAllowed: true, officeNetworks: '', version: 0 }],
    '/api/v1/punch-exemptions': [],
    'PUT /api/v1/punch-rules/b1': new Response(null, { status: 204 }),
  })
  expect(await screen.findByText('Kochi')).toBeDefined()
  const save = screen.getByRole('button', { name: 'Save' }) as HTMLButtonElement
  expect(save.disabled).toBe(true)
  fireEvent.click(screen.getAllByRole('checkbox')[0])
  fireEvent.change(screen.getByRole('textbox', { name: /Office network addresses/ }), { target: { value: '198.51.100.0/24' } })
  fireEvent.click(save)
  await waitFor(() => expect(calls.find((c) => c.method === 'PUT')).toBeDefined())
  expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({ gpsRequired: true, computerAllowed: true, officeNetworks: '198.51.100.0/24' })
})
