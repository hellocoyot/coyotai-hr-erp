import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { ExtraWorkPage } from './ExtraWorkPage'
import { MyExtraWorkPage } from './MyExtraWorkPage'
import { NoShiftButton } from './NoShiftSheet'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Call = { method: string; path: string; query: string; body: unknown }
const ROOT = '/api/v1/attendance/extra-work'

/** Renders a page at an address with the server's answers replaced; remembers what the page sent. */
function show(page: React.ReactNode, at: string, replies: Record<string, unknown>) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      const body = request.method === 'GET' ? undefined : await request.clone().json().catch(() => undefined)
      calls.push({ method: request.method, path: url.pathname, query: url.search, body })
      const reply = replies[`${request.method} ${url.pathname}`] ?? (request.method === 'GET' ? replies[url.pathname] : undefined)
      if (reply === undefined) return new Response(null, { status: 404 })
      if (reply instanceof Response) return reply.clone()
      return Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[at]}>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return calls
}

const settings = { '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H24' } }
const work = (over: Record<string, unknown> = {}) => ({
  id: 'x1', version: 3, kind: 'OVERTIME', status: 'WAITING', employeeId: 'e1', employeeNumber: 'TST-00001', employeeName: 'Asha Nair', date: '2027-01-04', startsAt: '2027-01-04T18:00:00', endsAt: '2027-01-04T20:00:00',
  reason: 'Month end', state: 'PLANNED', countsAs: 'OVERTIME', part: 'NONE', workedMinutes: 0, countedMinutes: 0, overtimeMinutes: 0, overLimitMinutes: 0, approvalStatus: 'NONE', forHr: false, ...over,
})
const detail = (over: Record<string, unknown> = {}, of: Record<string, unknown> = {}) => ({
  work: work(of), askedBy: 'Ravi Menon', punches: [], timeZone: 'Asia/Kolkata', history: [{ action: 'ASKED', at: '2027-01-03T04:00:00Z', by: 'Ravi Menon', note: 'Month end' }],
  canChange: false, canCancel: false, canAnswer: false, canDecide: false, ...over,
})
const page = (over: Record<string, unknown> = {}) => ({ items: [work()], total: 1, canAsk: true, extraShifts: true, shifts: [{ id: 's2', name: 'Night', startTime: '22:00:00', endTime: '06:00:00' }], ...over })
const done = () => new Response(null, { status: 204 })

test('a person opens a request from its message and accepts it', async () => {
  const calls = show(<MyExtraWorkPage />, '/me/extra-work?open=x1', { ...settings, '/api/v1/me/attendance/extra-work': [work()], [`${ROOT}/x1`]: detail({ canAnswer: true }), [`POST ${ROOT}/x1/answer`]: done() })
  const sheet = await screen.findByRole('dialog')
  expect(await within(sheet).findByText(/04\/01\/2027 · 18:00 to 20:00/)).toBeDefined()
  expect(within(sheet).getByText('Ravi Menon asked for this')).toBeDefined()
  fireEvent.click(within(sheet).getByRole('button', { name: 'Accept' }))
  await waitFor(() => expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ accept: true }))
})

test('declining needs a reason', async () => {
  const calls = show(<MyExtraWorkPage />, '/me/extra-work?open=x1', { ...settings, '/api/v1/me/attendance/extra-work': [work()], [`${ROOT}/x1`]: detail({ canAnswer: true }), [`POST ${ROOT}/x1/answer`]: done() })
  fireEvent.click(await screen.findByRole('button', { name: 'Decline' }))
  fireEvent.click(screen.getByRole('button', { name: 'Decline' }))
  expect(screen.getByText('Write why you decline, in 3 to 500 letters.')).toBeDefined()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
  fireEvent.change(screen.getByLabelText('Why is it declined?'), { target: { value: 'I have a doctor visit' } })
  fireEvent.click(screen.getByRole('button', { name: 'Decline' }))
  await waitFor(() => expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ accept: false, note: 'I have a doctor visit' }))
})

test('where the person chooses, comp off or extra pay must be chosen before accepting', async () => {
  const calls = show(<MyExtraWorkPage />, '/me/extra-work?open=x1', {
    ...settings, '/api/v1/me/attendance/extra-work': [], [`${ROOT}/x1`]: detail({ canAnswer: true }, { kind: 'DAY_OFF', benefit: 'EMPLOYEE_CHOOSES' }), [`POST ${ROOT}/x1/answer`]: done(),
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Accept' }))
  expect(screen.getByText('Choose what you want for this work.')).toBeDefined()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
  fireEvent.change(screen.getByLabelText(/What do you want/), { target: { value: 'EXTRA_PAY' } })
  fireEvent.click(screen.getByRole('button', { name: 'Accept' }))
  await waitFor(() => expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ accept: true, benefit: 'EXTRA_PAY' }))
})

test('the result shows the real times beside the plan', async () => {
  show(<ExtraWorkPage />, '/people/extra-work?open=x1', {
    ...settings, [ROOT]: page(),
    [`${ROOT}/x1`]: detail({ punches: [{ kind: 'IN', at: '2027-01-04T03:30:00Z' }, { kind: 'OUT', at: '2027-01-04T15:00:00Z' }] }, { status: 'TO_CONFIRM', state: 'WORKED', workedMinutes: 150, countedMinutes: 120, overtimeMinutes: 120, approvalStatus: 'PENDING' }),
  })
  expect(await screen.findByText('In 09:00 · Out 20:30')).toBeDefined()
  expect(screen.getByText('2h 30m')).toBeDefined()
  expect(screen.getAllByText('2h 00m overtime').length).toBeGreaterThan(0)
  expect(screen.queryByRole('button', { name: 'Accept' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Change' })).toBeNull()
})

test('the list is filtered by kind and status, and only who may ask gets the button', async () => {
  const calls = show(<ExtraWorkPage />, '/people/extra-work', { ...settings, [ROOT]: page({ canAsk: false }) })
  expect(await screen.findByRole('button', { name: 'Asha Nair' })).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Ask for extra work' })).toBeNull()
  fireEvent.change(screen.getByLabelText('Kind'), { target: { value: 'DAY_OFF' } })
  fireEvent.change(screen.getByLabelText('Status'), { target: { value: 'TO_CONFIRM' } })
  await waitFor(() => expect(calls.at(-1)?.query).toContain('kind=DAY_OFF&status=TO_CONFIRM'))
})

const asked = {
  ...settings, [ROOT]: page(),
  '/api/v1/companies/mine': { permissions: ['attendance.assign'], companies: [], modules: ['attendance'] },
  '/api/v1/employees/team': [{ id: 'e1', name: 'Asha Nair' }],
  [`POST ${ROOT}/check`]: { startsAt: '2027-01-04T18:00:00', endsAt: '2027-01-04T20:00:00', warnings: ['OVER_DAILY_LIMIT'] },
  [`POST ${ROOT}`]: Response.json({ id: 'x9' }, { status: 201 }),
}
async function choosePerson() {
  fireEvent.click(await screen.findByRole('combobox', { name: 'Person *' }))
  fireEvent.click(await screen.findByRole('option', { name: /Asha Nair/ }))
  fireEvent.change(screen.getByLabelText('Day *'), { target: { value: '2027-01-04' } })
}

test('on a working day overtime is asked from the end of the shift, with the warnings shown first', async () => {
  const calls = show(<ExtraWorkPage />, '/people/extra-work?ask=1', { ...asked, [`${ROOT}/day`]: { kind: 'WORKING', halfDayOff: false, shiftName: 'Day', startTime: '09:00:00', endTime: '18:00:00' } })
  await choosePerson()
  expect(await screen.findByText('Working day. Shift: Day, 09:00 to 18:00.')).toBeDefined()
  expect((screen.getByLabelText('From *') as HTMLInputElement).value).toBe('18:00')
  fireEvent.change(screen.getByLabelText('To *'), { target: { value: '20:00' } })
  expect(await screen.findByText(/more than the daily overtime limit/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Send the request' }))
  expect(await screen.findByText('Write a reason of 3 to 500 letters.')).toBeDefined()
  fireEvent.change(screen.getByLabelText('Reason *'), { target: { value: 'Month end' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send the request' }))
  await waitFor(() => expect(calls.find((c) => c.method === 'POST' && c.path === ROOT)?.body).toEqual({ employeeId: 'e1', kind: 'OVERTIME', date: '2027-01-04', startTime: '18:00', endTime: '20:00', reason: 'Month end' }))
})

test('on a weekly off, work on a day off is offered with the usual hours, and a refusal says why', async () => {
  show(<ExtraWorkPage />, '/people/extra-work?ask=1', {
    ...asked, [`${ROOT}/day`]: { kind: 'WEEKLY_OFF', halfDayOff: false, shiftName: 'Day', startTime: '09:00:00', endTime: '18:00:00' },
    [`POST ${ROOT}/check`]: Response.json({ code: 'extra.on-leave' }, { status: 400 }),
  })
  await choosePerson()
  const kind = (await screen.findAllByLabelText('Kind *'))[0]
  expect(within(kind).getAllByRole('option').map((o) => o.textContent)).toEqual(['Work on a day off', 'Extra shift'])
  expect((screen.getByLabelText('From *') as HTMLInputElement).value).toBe('09:00')
  expect(await screen.findByText('This person has leave on this day.')).toBeDefined()
})

test('people without a shift get one from their own first day', async () => {
  const people = [{ employeeId: 'e1', employeeNumber: 'T1', employeeName: 'Asha Nair', since: '2026-12-10', days: 4 }, { employeeId: 'e2', employeeNumber: 'T2', employeeName: 'Bino Paul', since: '2026-12-20', days: 0 }]
  const calls = show(<NoShiftButton />, '/people/attendance?noShift=1', {
    ...settings, '/api/v1/companies/mine': { permissions: ['attendance.assign'], companies: [], modules: ['attendance'] },
    '/api/v1/attendance/no-shift': people, '/api/v1/shifts': [{ id: 's1', name: 'Day', active: true, flexible: false, crossesMidnight: false, startTime: '09:00:00', endTime: '18:00:00' }],
    'POST /api/v1/shifts/assign': [{ employeeId: 'e1', done: true }],
  })
  fireEvent.click(await screen.findByRole('checkbox', { name: 'Choose all 2' }))
  fireEvent.click(screen.getByRole('button', { name: 'Give a shift' }))
  expect(await screen.findByText('Choose a shift.')).toBeDefined()
  await screen.findByRole('option', { name: /Day/ })
  fireEvent.change(screen.getByLabelText('Shift *'), { target: { value: 's1' } })
  fireEvent.click(screen.getByRole('button', { name: 'Give a shift' }))
  await waitFor(() => expect(calls.filter((c) => c.method === 'POST').map((c) => c.body)).toEqual([
    { employeeIds: ['e1'], shiftId: 's1', validFrom: '2026-12-10' },
    { employeeIds: ['e2'], shiftId: 's1', validFrom: '2026-12-20' },
  ]))
})
