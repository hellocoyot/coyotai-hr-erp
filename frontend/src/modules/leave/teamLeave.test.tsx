import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { Toaster } from 'sonner'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { EmployeeLeaveTab } from './EmployeeLeaveTab'
import { LeaveCalendarPage } from './LeaveCalendarPage'
import { monthWeeks } from './leaveCalendarValues'
import { typedDays } from './myLeaveValues'
import { TeamLeavePage } from './TeamLeavePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Sent = { method: string; path: string; body: unknown }
const LIST = '/api/v1/leave-requests'
const OF = '/api/v1/employees/e1/leave'

function show(page: ReactNode, replies: Record<string, unknown>) {
  const sent: Sent[] = []
  const asked: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      if (request.method === 'GET') asked.push(url.pathname + url.search)
      else {
        const typed = await request.text()
        sent.push({ method: request.method, path: url.pathname, body: typed.startsWith('{') ? JSON.parse(typed) : undefined })
      }
      const reply = replies[`${request.method} ${url.pathname}`]
      return reply === undefined ? new Response(null, { status: request.method === 'GET' ? 404 : 204 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        {page}
        <Toaster />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { sent, asked }
}

const day = (date: string) => ({ date, part: 'FULL', days: 1, between: false, cancelled: false })
const item = (over = {}, request = {}) => ({
  employeeId: 'e1', employeeNumber: 'EMP-7', employeeName: 'Asha Nair', limitsBroken: [], canOpenDocument: false, canCancelForThem: false,
  request: {
    id: 'r1', leaveTypeId: 'sl', leaveType: 'Sick leave', from: '2026-11-05', to: '2026-11-06', fromPart: 'FULL', toPart: 'FULL', days: 2, reason: 'Fever',
    status: 'APPROVED', documentNeeded: true, documentGiven: false, canGiveDocument: false, canCancel: true, cancelsAtOnce: false,
    dates: [day('2026-11-05'), day('2026-11-06')], cancellations: [], enteredByHr: false, askedAt: '2026-11-02T08:00:00Z', ...request,
  },
  ...over,
})
const page = (items: unknown[], canManage = true) => ({ items, total: items.length, types: [{ id: 'sl', name: 'Sick leave' }], canManage })
const balance = { yearStart: '2026-01-01', yearEnd: '2026-12-31', available: 7.5, credited: 11, taken: 2, waiting: 0, toCome: 1 }
const casual = { kind: { typeId: 'cl', name: 'Casual leave', paid: true, halfDays: true, balance }, byCase: false }
const maternity = { kind: { typeId: 'ml', name: 'Maternity leave', paid: true, halfDays: false, balance: { ...balance, yearStart: undefined, yearEnd: undefined, available: 0, taken: 0, toCome: 0 } }, byCase: true, caseDays: 84 }
const tab = (canManage: boolean, more = {}) => ({ [`GET ${OF}`]: { kinds: [casual, maternity], canManage }, [`GET ${LIST}`]: page([]), ...more })

test('the list shows whose leave it is, and "Document missing" is a filter', async () => {
  const { asked } = show(<TeamLeavePage />, { [`GET ${LIST}`]: page([item()]) })
  expect(await screen.findByText(/Sick leave · Thu 05\/11\/2026 – Fri 06\/11\/2026 · 2 days/)).toBeDefined()
  expect(screen.getByText('1 request')).toBeDefined()
  fireEvent.change(screen.getByLabelText('Status'), { target: { value: 'MISSING' } })
  await waitFor(() => expect(asked.some((a) => a.includes('documentMissing=true') && !a.includes('status='))).toBe(true))
  fireEvent.change(screen.getByLabelText('Status'), { target: { value: 'OPEN' } })
  await waitFor(() => expect(asked.some((a) => a.includes('status=OPEN') && a.includes('documentMissing=false'))).toBe(true))
})

test('a manager opens a request but can enter, cancel and open nothing more', async () => {
  show(<TeamLeavePage />, { [`GET ${LIST}`]: page([item({}, { documentGiven: true })], false) })
  fireEvent.click(await screen.findByRole('button', { name: 'Asha Nair' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Sick leave' }))
  expect(sheet.getByText('Given')).toBeDefined()
  expect(sheet.queryByRole('link', { name: 'Open the document' })).toBeNull()
  expect(sheet.queryByRole('button', { name: 'Cancel leave' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Enter leave', hidden: true })).toBeNull()
})

test('leave that HR entered shows the limits it went past and is taken back with a reason', async () => {
  const { sent } = show(<TeamLeavePage />, {
    [`GET ${LIST}`]: page([item({ canCancelForThem: true, canOpenDocument: true, limitsBroken: ['leave.notice', 'leave.max-days'] }, { enteredByHr: true, documentGiven: true })]),
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Asha Nair' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Sick leave' }))
  expect(sheet.getByText('Entered by HR')).toBeDefined()
  expect(sheet.getByText('Notice, Most days at a time')).toBeDefined()
  expect(sheet.getByRole('link', { name: 'Open the document' }).getAttribute('href')).toBe(`${LIST}/r1/document`)
  fireEvent.click(sheet.getByRole('button', { name: 'Cancel leave' }))
  fireEvent.change(sheet.getByLabelText('First day'), { target: { value: '2026-11-06' } })
  fireEvent.change(sheet.getByLabelText('Why?'), { target: { value: 'Wrong person' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Cancel these days' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: `${LIST}/r1/cancel`, body: { from: '2026-11-06', to: '2026-11-06', reason: 'Wrong person' } }]))
})

test('leave the person asked for can be cancelled by HR, and what HR cancelled before is shown', async () => {
  const before = { from: '2026-11-07', to: '2026-11-07', reason: 'Came to work', status: 'APPROVED', byHr: true }
  const wish = { from: '2026-11-06', to: '2026-11-06', reason: 'Better again', status: 'OPEN', approvalRequestId: 'a9', byHr: false }
  show(<TeamLeavePage />, { [`GET ${LIST}`]: page([item({ canCancelForThem: true }, { cancellations: [wish, before] })]) })
  fireEvent.click(await screen.findByRole('button', { name: 'Asha Nair' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Sick leave' }))
  expect(sheet.getByText(/^HR cancelled .*: Came to work$/)).toBeDefined()
  expect(sheet.getByText(/^The person asked to cancel/)).toBeDefined()
  fireEvent.click(sheet.getByRole('button', { name: 'Cancel leave' }))
  fireEvent.click(sheet.getByRole('button', { name: 'Cancel these days' }))
  expect(sheet.getByRole('alert').textContent).toContain('Write a reason')
})

test('entering leave past a limit needs a tick, and other days need a new one', async () => {
  const { sent } = show(
    <EmployeeLeaveTab employeeId="e1" name="Asha Nair" />,
    tab(true, {
      [`POST ${OF}/preview`]: { days: 1, dates: [day('2026-11-05')], documentNeeded: false, years: [], problemItems: [], broken: [{ code: 'leave.notice', items: ['7'] }] },
      [`POST ${OF}/requests`]: { id: 'r9' },
    }),
  )
  fireEvent.click(await screen.findByRole('button', { name: 'Enter leave' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Enter leave for Asha Nair' }))
  fireEvent.change(await sheet.findByLabelText('Kind of leave'), { target: { value: 'cl' } })
  fireEvent.change(sheet.getByLabelText('First day'), { target: { value: '2026-11-05' } })
  expect(await sheet.findByText('It must be asked for at least 7 days before it begins.')).toBeDefined()
  fireEvent.change(sheet.getByLabelText('Reason'), { target: { value: 'Phoned in sick' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Enter this leave' }))
  expect(sheet.getByRole('alert').textContent).toContain('Tick')
  fireEvent.click(sheet.getByLabelText('Enter it anyway'))
  fireEvent.change(sheet.getByLabelText('First day'), { target: { value: '2026-11-06' } })
  expect((sheet.getByLabelText('Enter it anyway') as HTMLInputElement).checked).toBe(false)
  fireEvent.click(sheet.getByLabelText('Enter it anyway'))
  fireEvent.click(sheet.getByRole('button', { name: 'Enter this leave' }))
  await waitFor(() => expect(sent.at(-1)?.path).toBe(`${OF}/requests`))
  expect(sent.at(-1)?.body).toEqual({ breakLimits: true, leave: { leaveTypeId: 'cl', from: '2026-11-06', to: '2026-11-06', fromPart: 'FULL', toPart: 'FULL', reason: 'Phoned in sick' } })
})

test('a balance opens with its lines and is corrected with a reason', async () => {
  const { sent } = show(
    <EmployeeLeaveTab employeeId="e1" name="Asha Nair" />,
    tab(true, { [`GET ${OF}/kinds/cl/lines`]: [{ date: '2026-11-02', kind: 'ADJUSTMENT', days: 1, note: 'Worked on a holiday' }] }),
  )
  fireEvent.click(await screen.findByRole('button', { name: /Casual leave/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Casual leave' }))
  expect(await sheet.findByText('Worked on a holiday')).toBeDefined()
  fireEvent.click(sheet.getByRole('button', { name: 'Correct the balance' }))
  fireEvent.change(sheet.getByLabelText('What to do'), { target: { value: 'take' } })
  fireEvent.change(sheet.getByLabelText('Days'), { target: { value: '1,55' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  expect(sheet.getByRole('alert').textContent).toContain('At most one decimal')
  fireEvent.change(sheet.getByLabelText('Days'), { target: { value: '1,5' } })
  fireEvent.change(sheet.getByLabelText('Reason'), { target: { value: 'Counted twice' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: `${OF}/adjustments`, body: { leaveTypeId: 'cl', days: -1.5, reason: 'Counted twice' } }]))
})

test('maternity days are given for a case, with the days of the policy filled in', async () => {
  const { sent } = show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, tab(true, { [`GET ${OF}/kinds/ml/lines`]: [] }))
  fireEvent.click(await screen.findByRole('button', { name: /Maternity leave/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Maternity leave' }))
  expect(sheet.queryByRole('button', { name: 'Opening balance' })).toBeNull()
  fireEvent.click(sheet.getByRole('button', { name: 'Give days' }))
  expect((sheet.getByLabelText('Days') as HTMLInputElement).value).toBe('84')
  fireEvent.change(sheet.getByLabelText('Can be used from'), { target: { value: '2026-12-01' } })
  fireEvent.change(sheet.getByLabelText('Reason'), { target: { value: 'First child' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Give these days' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: `${OF}/cases`, body: { leaveTypeId: 'ml', days: 84, from: '2026-12-01', reason: 'First child' } }]))
})

test('an opening balance is saved for a day', async () => {
  const { sent } = show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, tab(true, { [`GET ${OF}/kinds/cl/lines`]: [] }))
  fireEvent.click(await screen.findByRole('button', { name: /Casual leave/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Casual leave' }))
  fireEvent.click(sheet.getByRole('button', { name: 'Opening balance' }))
  fireEvent.change(sheet.getByLabelText('At the end of'), { target: { value: '2025-12-31' } })
  fireEvent.change(sheet.getByLabelText('Days left'), { target: { value: '0' } })
  expect(sheet.queryByRole('button', { name: 'Remove the opening balance' })).toBeNull()
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: `${OF}/openings/cl`, body: { date: '2025-12-31', days: 0 } }]))
})

const yearEnd = { yearStart: '2026-01-01', yearEnd: '2026-12-31', closed: false, left: 36, carried: 30, encashed: 6, lapsed: 0, canWish: true }

test('HR sees the year end of a balance and enters how many days to pay out', async () => {
  const kinds = [{ ...casual, yearEnd: { ...yearEnd, wish: 4 } }]
  const { sent } = show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, { ...tab(true, { [`GET ${OF}/kinds/cl/lines`]: [] }), [`GET ${OF}`]: { kinds, canManage: true } })
  fireEvent.click(await screen.findByRole('button', { name: /Casual leave/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Casual leave' }))
  expect(sheet.getByText('Preview for 31/12/2026')).toBeDefined()
  expect(sheet.getByText('30 days carried over · 6 days paid out')).toBeDefined()
  fireEvent.click(sheet.getByRole('button', { name: 'Days to pay out' }))
  fireEvent.change(sheet.getByLabelText('Days'), { target: { value: '0' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  expect(sheet.getByRole('alert').textContent).toContain('Write a number of days')
  fireEvent.change(sheet.getByLabelText('Days'), { target: { value: '10' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: `${OF}/payouts/cl`, body: { yearStart: '2026-01-01', days: 10 } }]))
  fireEvent.click(await sheet.findByRole('button', { name: 'Days to pay out' }))
  fireEvent.click(sheet.getByRole('button', { name: 'Take the wish back' }))
  await waitFor(() => expect(sent.at(-1)?.body).toEqual({ yearStart: '2026-01-01' }))
})

test('the year end of everyone, for who may see all leave; a manager has no such button', async () => {
  const mayView = { 'GET /api/v1/companies/mine': { permissions: ['leave.view'], companies: [], modules: ['leave'] } }
  const ME = { [`GET ${LIST}`]: page([]) }
  const minus = { ...yearEnd, closed: true, left: -2, carried: -2, encashed: 0 }
  const items = [
    { employeeId: 'e1', employeeNumber: 'EMP-7', employeeName: 'Asha Nair', kinds: [{ leaveType: 'Earned leave', yearEnd }, { leaveType: 'Casual leave', yearEnd: minus }] },
    { employeeId: 'e2', employeeNumber: 'EMP-8', employeeName: 'Ravi Menon', kinds: [] },
    { employeeId: 'e3', employeeNumber: 'EMP-9', employeeName: 'Mira Das', kinds: [], previewFrom: '2026-12-01' },
  ]
  show(<TeamLeavePage />, ME)
  expect(await screen.findByText('No leave found.')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Year end' })).toBeNull()
  cleanup()
  show(<TeamLeavePage />, { ...ME, ...mayView, 'GET /api/v1/leave-year-ends': { items, total: 2 } })
  fireEvent.click(await screen.findByRole('button', { name: 'Year end' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Year end' }))
  expect((await sheet.findByRole('link', { name: 'Asha Nair' })).getAttribute('href')).toBe('/people/employees/e1?tab=leave')
  expect(sheet.getByText('30 days carried over · 6 days paid out')).toBeDefined()
  expect(sheet.getByText('2 days below zero, taken along to the next year')).toBeDefined()
  expect(sheet.getByText('Nothing is left at the year end.')).toBeDefined()
  expect(sheet.getByText('The preview shows from 01/12/2026.')).toBeDefined()
})

test('without the right to change, the tab only shows', async () => {
  show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, tab(false, { [`GET ${OF}/kinds/cl/lines`]: [] }))
  fireEvent.click(await screen.findByRole('button', { name: /Casual leave/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Casual leave' }))
  expect(await sheet.findByText('Nothing yet this year.')).toBeDefined()
  expect(sheet.queryByRole('button', { name: 'Correct the balance' })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Enter leave', hidden: true })).toBeNull()
})

test('typed days', () => {
  expect(['2', '2,5', '-1.5', ' 366 '].map(typedDays)).toEqual([2, 2.5, -1.5, 366])
  expect(['', '2.55', '367', 'many', '1e2'].map(typedDays)).toEqual([undefined, undefined, undefined, undefined, undefined])
})

const compOff = { kind: { typeId: 'co', name: 'Comp off', paid: true, halfDays: true, earned: [], balance: { available: 0, credited: 0, taken: 0, waiting: 0, toCome: 0 } }, byCase: false }

test('HR gives a comp off for a day worked and can only take days away otherwise', async () => {
  const { sent } = show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, { ...tab(true), [`GET ${OF}`]: { kinds: [compOff], canManage: true }, [`GET ${OF}/kinds/co/lines`]: [] })
  fireEvent.click(await screen.findByRole('button', { name: /Comp off/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Comp off' }))
  expect(sheet.queryByRole('button', { name: 'Opening balance' })).toBeNull()
  fireEvent.click(sheet.getByRole('button', { name: 'Give a comp off' }))
  fireEvent.click(sheet.getByRole('button', { name: 'Give these days' }))
  expect(sheet.getByRole('alert').textContent).toContain('Choose the day worked')
  fireEvent.change(sheet.getByLabelText('Day worked'), { target: { value: '2026-12-06' } })
  fireEvent.change(sheet.getByLabelText('How much'), { target: { value: '0.5' } })
  fireEvent.change(sheet.getByLabelText('Reason'), { target: { value: 'Stock taking' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Give these days' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: `${OF}/comp-off`, body: { leaveTypeId: 'co', worked: '2026-12-06', days: 0.5, reason: 'Stock taking' } }]))
  fireEvent.click(await sheet.findByRole('button', { name: 'Take days away' }))
  expect(sheet.queryByLabelText('What to do')).toBeNull()
  fireEvent.change(sheet.getByLabelText('Days'), { target: { value: '1' } })
  fireEvent.change(sheet.getByLabelText('Reason'), { target: { value: 'Entered twice' } })
  fireEvent.click(sheet.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent.at(-1)?.body).toEqual({ leaveTypeId: 'co', days: -1, reason: 'Entered twice' }))
})

test('HR picks an optional holiday for someone', async () => {
  const path = '/api/v1/employees/e1/optional-holidays'
  const { sent } = show(<EmployeeLeaveTab employeeId="e1" name="Asha Nair" />, {
    ...tab(true),
    [`GET ${path}`]: { year: 2026, limit: 2, picked: 1, days: [{ date: '2026-08-26', name: 'Onam', picked: true, onWeeklyOff: false, canChange: false }, { date: '2026-12-30', name: 'Local feast', picked: false, onWeeklyOff: false, canChange: true }] },
  })
  expect(await screen.findByText('1 of 2 picked')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Undo Onam' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Pick Local feast' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: `${path}/2026-12-30`, body: undefined }]))
})

test('the calendar shows names on each day, and a day opens as a list', async () => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-10T12:00:00') })
  const away = (name: string, over = {}) => ({ employeeId: name, name, part: 'FULL', leaveType: 'Casual leave', waiting: false, ...over })
  const days = Array.from({ length: 31 }, (_, i) => ({ date: `2026-12-${String(i + 1).padStart(2, '0')}`, weeklyOff: (i + 1) % 7 === 6, half: false, people: [] as unknown[] }))
  days[13].people = [away('Asha Nair'), away('Bela Das', { waiting: true }), away('Chitra Rao', { part: 'FIRST' }), away('Dev Iyer', { leaveType: undefined })]
  const { asked } = show(<LeaveCalendarPage />, { 'GET /api/v1/leave-calendar': { month: '2026-12-01', offsOf: 'Kochi', hasTeam: true, days } })
  vi.useRealTimers()
  fireEvent.click(await screen.findByRole('button', { name: 'Mon 14/12/2026, 4 people away' }))
  expect(asked.some((a) => a.includes('month=2026-12-01'))).toBe(true)
  expect(screen.getByText('+1 more')).toBeDefined()
  expect(screen.getByText('Weekly offs and holidays of Kochi')).toBeDefined()
  const list = within(await screen.findByRole('dialog', { name: 'Mon 14/12/2026' })).getAllByRole('listitem')
  expect(list.map((l) => l.textContent)).toEqual(['Asha NairCasual leave', 'Bela DasCasual leaveWaiting', 'Chitra RaoCasual leave · First half', 'Dev IyerOptional holiday'])
})

test('the list of days on a phone keeps a space between the date and the holiday', async () => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2027-01-10T12:00:00') })
  const days = [{ date: '2027-01-26', holiday: 'Republic Day', weeklyOff: false, half: false, people: [] }]
  show(<LeaveCalendarPage />, { 'GET /api/v1/leave-calendar': { month: '2027-01-01', hasTeam: true, days } })
  vi.useRealTimers()
  expect((await screen.findByText(/26\/01\/2027/, { selector: 'p' })).textContent).toBe('Tue 26/01/2027 Republic Day')
})

test('a month begins under its weekday', () => {
  const weeks = monthWeeks('2027-02', [{ date: '2027-02-01' }, { date: '2027-02-28' }])
  expect(weeks).toHaveLength(4)
  expect([weeks[0][0]?.date, weeks[3][6]?.date]).toEqual(['2027-02-01', '2027-02-28'])
  expect(monthWeeks('2027-08', [])).toHaveLength(6)
})
