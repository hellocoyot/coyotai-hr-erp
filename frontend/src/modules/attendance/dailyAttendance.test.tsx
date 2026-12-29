import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { DayBadges } from './DayLine'
import { AttendancePage } from './AttendancePage'
import { AttendanceRulesSetup } from './AttendanceRulesSetup'
import { MyAttendancePage } from './MyAttendancePage'
import { currentMonth } from './attendanceValues'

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

const month = currentMonth()
const settings = { '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H24' } }

const day = (date: string, over: Record<string, unknown> = {}) => ({
  employeeId: 'e1', employeeNumber: 'TST-00001', employeeName: 'Asha Nair', date, status: 'PRESENT', branchName: 'Kochi', shiftName: 'Day shift',
  workedMinutes: 510, lateMinutes: 0, earlyMinutes: 0, overtimeMinutes: 0, overtimeStatus: 'NONE', workedOnOffDay: false, overtimeForHr: false, dayOffStatus: 'NONE', dayOffForHr: false, overLimitMinutes: 0, longDutyMinutes: 0, extraWork: [],
  firstIn: `${date}T03:30:00Z`, lastOut: `${date}T13:00:00Z`, timeZone: 'Asia/Kolkata', ...over,
})

test('missed time that was credited stands beside the real hours', () => {
  render(<DayBadges day={day(`${month}-02`, { workedMinutes: 540, creditMinutes: 60, regularized: 'REMOVE_MARKS' }) as never} />)
  expect(screen.getByText(/^Credit 1h/)).toBeDefined()
  cleanup()
  render(<DayBadges day={day(`${month}-02`, { creditMinutes: 0 }) as never} />)
  expect(screen.queryByText(/^Credit/)).toBeNull()
})

test('my attendance shows the month summary, the calendar and each day with its marks', async () => {
  show(<MyAttendancePage />, {
    ...settings,
    '/api/v1/me/attendance': [
      day(`${month}-02`, { overtimeMinutes: 30, overtimeStatus: 'APPROVED' }),
      day(`${month}-03`, { status: 'HALF_DAY', lateMinutes: 25, workedMinutes: 240 }),
      day(`${month}-04`, { status: 'ABSENT', workedMinutes: 0, firstIn: null, lastOut: null }),
      day(`${month}-05`, { status: 'NOT_EMPLOYED', workedMinutes: 0, firstIn: null, lastOut: null }),
    ],
  })
  // In the calendar the late day carries a mark, read out with its name.
  expect(await screen.findByRole('button', { name: /, Half day, Late 0h 25m$/ })).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'List' }))
  expect(screen.getByText('Late 0h 25m')).toBeDefined()
  expect(screen.getByText('Overtime 0h 30m approved')).toBeDefined()
  // Counted in the summary: one present, one half day, one absent, 30 minutes of approved overtime.
  const summary = screen.getByText('Overtime (approved)').closest('div')?.textContent
  expect(summary).toContain('0h 30m')
  expect(screen.getAllByText('Present').length).toBeGreaterThan(1)
  // 03:30 UTC is 09:00 in Kolkata; the person who is not employed that day is not listed.
  expect(screen.getAllByText(/09:00 → 18:30/).length).toBeGreaterThan(0)
  expect(screen.queryByText('Not employed')).toBeNull()
  expect(screen.getByLabelText('Previous month')).toBeDefined()
})

test('a tap on a day shows its punches, and from there the day can be put right', async () => {
  const date = `${month}-03`
  const calls = show(<MyAttendancePage />, {
    ...settings,
    '/api/v1/me/attendance': [day(date, { status: 'HALF_DAY', lateMinutes: 25, workedMinutes: 240 })],
    '/api/v1/me/punches': [
      { id: 'p2', kind: 'OUT', punchedAt: `${date}T08:00:00Z`, businessDate: date, source: 'PHONE', branchName: 'Kochi', timeZone: 'Asia/Kolkata', cancelled: false },
      { id: 'p1', kind: 'IN', punchedAt: `${date}T03:55:00Z`, businessDate: date, source: 'PHONE', branchName: 'Kochi', timeZone: 'Asia/Kolkata', cancelled: false },
    ],
    '/api/v1/me/corrections/day': { date, punches: [], canRegularize: true, hasMarks: true, status: 'HALF_DAY' },
  })
  expect((await screen.findByText('Days late')).closest('div')?.textContent).toContain('1')
  // The day in the calendar says in words what its colour means; a day without a result cannot be opened.
  expect(screen.queryByRole('button', { name: /^\w+ 04\// })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: /^\w+ 03\/.*, Half day, Late 0h 25m$/ }))
  const panel = within(await screen.findByRole('dialog'))
  // 03:55 and 08:00 UTC are 09:25 and 13:30 in Kolkata, the latest on top.
  const punches = (await panel.findAllByRole('listitem')).map((li) => li.textContent)
  expect(punches).toEqual(['Out13:30Phone', 'In09:25Phone'])
  fireEvent.click(panel.getByRole('button', { name: 'Ask for a correction' }))
  expect(((await panel.findByLabelText('Day')) as HTMLInputElement).value).toBe(date)
  expect(await panel.findByRole('button', { name: 'Send for approval' })).toBeDefined()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
})

test('on a wide screen the latest day stands beside the calendar, and a tap shows another day there', async () => {
  vi.stubGlobal('matchMedia', () => ({ matches: true, addEventListener: () => {}, removeEventListener: () => {} }))
  show(<MyAttendancePage />, {
    ...settings,
    '/api/v1/me/attendance': [day(`${month}-02`, { workedMinutes: 495 }), day(`${month}-03`, { status: 'HALF_DAY', workedMinutes: 245 })],
    '/api/v1/me/punches': [],
    '/api/v1/me/corrections/day': { date: `${month}-02`, punches: [], canRegularize: true, hasMarks: false, status: 'PRESENT' },
  })
  expect(await screen.findByText('4h 05m')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: /^\w+ 02\/.*, Present$/ }))
  expect(await screen.findByText('8h 15m')).toBeDefined()
  expect(screen.queryByText('4h 05m')).toBeNull()
  expect(screen.queryByRole('dialog')).toBeNull()
  // One button for the day in sight; it opens the form for that day.
  fireEvent.click(screen.getByRole('button', { name: 'Ask for a correction' }))
  expect(((await screen.findByLabelText('Day')) as HTMLInputElement).value).toBe(`${month}-02`)
})

test('my attendance says so when there is nothing yet', async () => {
  show(<MyAttendancePage />, { ...settings, '/api/v1/me/attendance': [] })
  expect(await screen.findByText('No days to show for this month yet.')).toBeDefined()
})

const hr = (canManage: boolean) => ({
  ...settings,
  '/api/v1/companies/mine': { permissions: ['attendance.view', ...(canManage ? ['attendance.manage'] : [])], companies: [], modules: ['attendance', 'reports'] },
  '/api/v1/attendance/totals': [
    { employeeId: 'e1', employeeNumber: 'TST-00001', employeeName: 'Asha Nair', present: 18, halfDays: 1, absent: 2, weeklyOffs: 4, holidays: 1, missingPunch: 1, noShift: 0, lateDays: 3, earlyDays: 0, workedOffDays: 0, workedMinutes: 9000, overtimeApprovedMinutes: 90, overtimePendingMinutes: 30, extraShiftsApproved: 0, extraOvertimeApprovedMinutes: 0, extraShiftsPending: 0, overLimitMinutes: 0, longDutyDays: 0, dayOffExtraPayMinutes: 0 },
  ],
  '/api/v1/attendance/days': { canManage, total: 1, items: [day(`${month}-02`, { status: 'MISSING_PUNCH', lastOut: null, workedMinutes: 0 })] },
})

test('HR sees the month totals of each person, then the days, and may calculate again only with the right', async () => {
  const calls = show(<AttendancePage />, { ...hr(true), 'POST /api/v1/attendance/recalculate': { changed: 4 } })
  expect(await screen.findByText('Asha Nair')).toBeDefined()
  // Each number stands under its own heading.
  const cells = within(screen.getByRole('table', { name: 'Month totals' }))
  const value = (heading: string) => cells.getAllByRole('cell')[cells.getAllByRole('columnheader').findIndex((h) => h.textContent === heading)].textContent
  expect(['Present', 'Half days', 'Absent', 'Days off', 'Days late', 'Worked', 'Overtime'].map(value)).toEqual(['18', '1', '2', '5', '3', '150h 00m', '1h 30m'])
  expect(screen.getByText(/1 missing punch/)).toBeDefined()
  expect(screen.getByText(/overtime waiting 0h 30m/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Day by day' }))
  expect(await screen.findByText('Missing punch')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Calculate again' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.path === '/api/v1/attendance/recalculate')).toBe(true))
  const sent = calls.find((c) => c.method === 'POST')?.body as { from: string; to: string; employeeId?: string }
  expect(sent.from).toBe(`${month}-01`)
  expect(sent.employeeId).toBeUndefined()
})

test('days without a shift are counted under To check', async () => {
  const totals = hr(true)['/api/v1/attendance/totals'] as object[]
  show(<AttendancePage />, { ...hr(true), '/api/v1/attendance/totals': [{ ...totals[0], missingPunch: 0, overtimePendingMinutes: 0, noShift: 3 }] })
  expect(await screen.findByText('3 days without a shift')).toBeDefined()
})

test('HR decides the overtime of someone without a sign-in; a rejection needs a reason', async () => {
  const waiting = day(`${month}-02`, { overtimeMinutes: 120, overtimeStatus: 'PENDING', overtimeForHr: true })
  const replies = { ...hr(true), '/api/v1/attendance/days': { canManage: true, total: 1, items: [waiting] }, 'POST /api/v1/attendance/days/overtime': new Response(null, { status: 204 }) }
  const calls = show(<AttendancePage />, replies)
  fireEvent.click(await screen.findByRole('button', { name: 'Day by day' }))
  expect(await screen.findByText('No request was sent because the person had no sign-in. You decide this overtime here.')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Reject' }))
  expect((screen.getByRole('button', { name: 'Reject' }) as HTMLButtonElement).disabled).toBe(true)
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
  fireEvent.click(screen.getByRole('button', { name: 'Approve overtime' }))
  const sent = () => calls.find((c) => c.method === 'POST')
  await waitFor(() => expect(sent()).toBeDefined())
  expect(sent()).toMatchObject({ path: '/api/v1/attendance/days/overtime', body: { employeeId: 'e1', date: `${month}-02`, approve: true } })
})

test('HR decides work on a day off of someone without a sign-in', async () => {
  const waiting = day(`${month}-02`, { status: 'WEEKLY_OFF', workedOnOffDay: true, dayOffStatus: 'PENDING', dayOffForHr: true })
  const replies = { ...hr(true), '/api/v1/attendance/days': { canManage: true, total: 1, items: [waiting] }, 'POST /api/v1/attendance/days/day-off': new Response(null, { status: 204 }) }
  const calls = show(<AttendancePage />, replies)
  fireEvent.click(await screen.findByRole('button', { name: 'Day by day' }))
  expect(await screen.findByText('Worked on a day off, waiting for approval')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Reject' }))
  fireEvent.change(screen.getByLabelText('Why is it rejected?'), { target: { value: 'Not agreed' } })
  fireEvent.click(screen.getByRole('button', { name: 'Reject' }))
  const sent = () => calls.find((c) => c.method === 'POST')
  await waitFor(() => expect(sent()).toBeDefined())
  expect(sent()).toMatchObject({ path: '/api/v1/attendance/days/day-off', body: { employeeId: 'e1', date: `${month}-02`, approve: false, reason: 'Not agreed' } })
})

test('days off worked that wait for approval are counted under To check', async () => {
  const totals = hr(true)['/api/v1/attendance/totals'] as object[]
  show(<AttendancePage />, { ...hr(true), '/api/v1/attendance/totals': [{ ...totals[0], workedOffDays: 3, workedOffPendingDays: 2 }] })
  expect(await screen.findByText('2 days off worked, waiting for approval')).toBeDefined()
  expect(screen.getByText('worked on 3 days off')).toBeDefined()
})

test('overtime with a request, or seen by a manager, has no buttons here', async () => {
  const waiting = day(`${month}-02`, { overtimeMinutes: 120, overtimeStatus: 'PENDING' })
  show(<AttendancePage />, { ...hr(true), '/api/v1/attendance/days': { canManage: true, total: 1, items: [waiting] } })
  fireEvent.click(await screen.findByRole('button', { name: 'Day by day' }))
  expect(await screen.findByText('Overtime 2h 00m waiting for approval')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Approve overtime' })).toBeNull()
})

test('people who set up attendance see what is missing, with links; others see nothing', async () => {
  const problems = [
    { kind: 'NO_SHIFT', count: 1, names: ['Kochi'], people: 3 },
    { kind: 'NO_HOLIDAYS', count: 7, names: ['Aluva', 'Kochi', 'Kollam', 'Pune', 'Thrissur'], year: 2027 },
    { kind: 'NO_MANAGER', count: 1, names: ['Mira Das'] },
  ]
  const answers = { ...hr(true), '/api/v1/attendance/setup-check': problems, '/api/v1/leave-policies/coverage': { employees: 14, withoutPolicy: 2 } }
  const calls = show(<AttendancePage />, answers)
  expect(await screen.findByText('Asha Nair')).toBeDefined()
  expect(screen.queryByText('Set-up to finish')).toBeNull()
  expect(calls.some((c) => c.path === '/api/v1/attendance/setup-check')).toBe(false)
  cleanup()
  show(<AttendancePage />, { ...answers, '/api/v1/companies/mine': { permissions: ['attendance.view', 'attendance.setup', 'leave.setup'], companies: [], modules: ['attendance', 'leave'] } })
  const box = within(await screen.findByRole('region', { name: 'Set-up to finish' }))
  expect(box.getByText('3 people have no shift (Kochi). Their days are not worked out.')).toBeDefined()
  expect(box.getByText('No holidays for 2027 in Aluva, Kochi, Kollam, Pune, Thrissur and 2 more. They would count as working days.')).toBeDefined()
  expect(box.getByText('Mira Das has no manager. Requests go to the Company admins.')).toBeDefined()
  expect(await box.findByText('2 of 14 people fit no policy and only have Loss of pay.')).toBeDefined()
  expect(box.getAllByRole('link').map((a) => a.getAttribute('href'))).toEqual(['/setup/shifts', '/setup/holidays', '/people/employees', '/setup/leave-policies'])
})

test('a manager without the manage right cannot calculate again', async () => {
  show(<AttendancePage />, hr(false))
  expect(await screen.findByText('Asha Nair')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Calculate again' })).toBeNull()
})

/** What the employee search answers when HR may see employees. */
const people = { items: [{ id: 'e2', name: 'Ravi Menon', employeeNumber: 'TST-00002', status: 'ACTIVE' }], total: 1 }

test('the Excel file has only the person chosen on the page', async () => {
  const replies = hr(false)
  show(<AttendancePage />, { ...replies, '/api/v1/companies/mine': { ...replies['/api/v1/companies/mine'], permissions: ['attendance.view', 'employee.view'] }, '/api/v1/employees': people })
  const file = () => new URL(screen.getByRole('link', { name: 'Export to Excel' }).getAttribute('href')!, 'http://localhost')
  await screen.findByRole('link', { name: 'Export to Excel' })
  expect(file().searchParams.has('f.employee')).toBe(false)
  fireEvent.click(screen.getByRole('combobox', { name: 'Person' }))
  fireEvent.click(await screen.findByRole('option', { name: /Ravi Menon/ }))
  expect(file().searchParams.get('f.employee')).toBe('e2')
  fireEvent.click(screen.getByRole('button', { name: 'Clear Person' }))
  expect(file().searchParams.has('f.employee')).toBe(false)
})

test('the Excel file follows the view: the month totals, the days, or only the days with something waiting', async () => {
  show(<AttendancePage />, hr(false))
  const file = () => new URL(screen.getByRole('link', { name: 'Export to Excel' }).getAttribute('href')!, 'http://localhost')
  await screen.findByRole('link', { name: 'Export to Excel' })
  expect(file().pathname).toBe('/api/v1/reports/attendance-totals/export')
  expect(file().searchParams.get('f.from')).toBe(`${month}-01`)
  fireEvent.click(screen.getByRole('button', { name: 'Day by day' }))
  expect(file().pathname).toBe('/api/v1/reports/attendance-days/export')
  expect(file().searchParams.has('f.waiting')).toBe(false)
  fireEvent.click(screen.getByRole('checkbox', { name: 'Only days with something waiting' }))
  expect(file().searchParams.get('f.waiting')).toBe('waiting')
  // The totals have no such choice, so the tick does not travel with them.
  fireEvent.click(screen.getByRole('button', { name: 'Month totals' }))
  expect(file().pathname).toBe('/api/v1/reports/attendance-totals/export')
  expect(file().searchParams.has('f.waiting')).toBe(false)
})

const rules = { dayOffNeedsApproval: true, overtimeMinMinutes: 30, overtimeDailyLimitMinutes: 240, overtimeNeedsApproval: true, overtimeRateWorking: 1.5, missingInAlertMinutes: 30, missingOutAlertMinutes: 60, version: 4, correctionMonthlyLimit: 0, extraShifts: false, extraShiftCounts: 'OVERTIME', extraShiftLimited: false, longDutyMinutes: 720, extraWorkAnswer: true, overtimeLateFirst: false, weeklyOffBenefit: 'COMP_OFF', holidayBenefit: 'COMP_OFF' }
const months = (canUnlock: boolean) => ({
  canUnlock,
  months: Array.from({ length: 12 }, (_, i) => ({
    legalEntityId: 'le1', legalEntityName: 'Alpha Pvt', monthStart: `${new Date().getFullYear()}-${String(i + 1).padStart(2, '0')}-01`, locked: i === 0,
  })),
})

test('the rules are saved with their version, and a bad number is not sent', async () => {
  const calls = show(<AttendanceRulesSetup />, {
    '/api/v1/companies/mine': { permissions: ['attendance.setup'], companies: [], modules: ['attendance', 'reports'] },
    '/api/v1/attendance/rules': rules,
    'PUT /api/v1/attendance/rules': new Response(null, { status: 204 }),
  })
  const limit = await screen.findByLabelText('Most overtime in a day (hours)')
  expect((limit as HTMLInputElement).value).toBe('4')
  fireEvent.change(screen.getByLabelText('Rate on a working day'), { target: { value: '0.5' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText(/Check the numbers/)).toBeDefined()
  expect(calls.some((c) => c.method === 'PUT')).toBe(false)
  fireEvent.change(screen.getByLabelText('Rate on a working day'), { target: { value: '1.75' } })
  fireEvent.change(limit, { target: { value: '3' } })
  const dayOff = screen.getByRole('checkbox', { name: /Work on a day off must be confirmed/ })
  expect((dayOff as HTMLInputElement).checked).toBe(true)
  fireEvent.click(dayOff)
  fireEvent.change(screen.getByLabelText('New rules count from'), { target: { value: '2027-01-01' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({ overtimeDailyLimitMinutes: 180, overtimeRateWorking: 1.75, overtimeNeedsApproval: true, dayOffNeedsApproval: false, rulesFrom: '2027-01-01', version: 4 })
})

test('a company switches extra shifts on, chooses how they count, and can switch the long duty warning off', async () => {
  const calls = show(<AttendanceRulesSetup />, {
    '/api/v1/companies/mine': { permissions: ['attendance.setup'], companies: [], modules: ['attendance', 'reports'] },
    '/api/v1/attendance/rules': rules,
    'PUT /api/v1/attendance/rules': new Response(null, { status: 204 }),
  })
  const on = await screen.findByRole('checkbox', { name: /People can be given extra shifts/ })
  expect(screen.queryByLabelText('An extra shift counts as')).toBeNull() // off: nothing more to choose
  fireEvent.click(on)
  expect(screen.getByRole('checkbox', { name: /The daily overtime limit also holds/ })).toBeDefined()
  fireEvent.change(screen.getByLabelText('An extra shift counts as'), { target: { value: 'SECOND_SHIFT' } })
  expect(screen.queryByRole('checkbox', { name: /The daily overtime limit also holds/ })).toBeNull()
  const longDuty = screen.getByLabelText('Warn about duty longer than (hours)')
  expect((longDuty as HTMLInputElement).value).toBe('12')
  fireEvent.change(longDuty, { target: { value: '' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({ extraShifts: true, extraShiftCounts: 'SECOND_SHIFT', extraShiftLimited: false, longDutyMinutes: 0 })
})

const extra = (over: Record<string, unknown> = {}) => ({
  id: 'x1', version: 0, kind: 'EXTRA_SHIFT', status: 'TO_CONFIRM', employeeId: 'e1', employeeNumber: 'TST-00001', employeeName: 'Asha Nair', date: '2026-12-31', startsAt: '2026-12-31T22:00:00', endsAt: '2027-01-01T06:00:00',
  shiftId: 's2', shiftName: 'Night', state: 'WORKED', countsAs: 'OVERTIME', part: 'FULL', workedMinutes: 480, countedMinutes: 480, overtimeMinutes: 480, overLimitMinutes: 0, approvalStatus: 'PENDING', forHr: false, ...over,
})

test('a day shows its extra work, the hours over the limit and a long duty', () => {
  const badges = (over: Record<string, unknown>) => {
    cleanup()
    render(<DayBadges day={day(`${month}-02`, over) as never} />)
  }
  badges({ overLimitMinutes: 240, longDutyMinutes: 960, extraWork: [extra()] })
  expect(screen.getByText('4h 00m over the overtime limit, not counted')).toBeDefined()
  expect(screen.getByText('Long duty: 16h 00m')).toBeDefined()
  expect(screen.getByText('Extra shift Night: 8h 00m overtime. Waiting to be confirmed')).toBeDefined()
  badges({ extraWork: [extra({ countsAs: 'SECOND_SHIFT', status: 'CONFIRMED' }), extra({ id: 'x2', kind: 'DAY_OFF', status: 'REJECTED', countedMinutes: 270 })] })
  expect(screen.getByText('Extra shift Night: 1 shift, 8h 00m. Confirmed')).toBeDefined()
  expect(screen.getByText('Work on a day off: 4h 30m. Not confirmed')).toBeDefined()
  badges({ extraWork: [extra({ kind: 'OVERTIME', state: 'NOT_WORKED', status: 'NOT_WORKED', approvalStatus: 'NONE' })] })
  expect(screen.getByText('Overtime: Not worked')).toBeDefined()
})

test('who may ask gets the button for extra work; who only looks does not', async () => {
  const permissions = (list: string[]) => ({ '/api/v1/companies/mine': { permissions: list, companies: [], modules: ['attendance', 'reports'] } })
  show(<AttendancePage />, { ...hr(true), ...permissions(['attendance.view', 'attendance.assign']), '/api/v1/attendance/no-shift': [] })
  expect((await screen.findByRole('link', { name: 'Ask for extra work' })).getAttribute('href')).toBe('/people/extra-work?ask=1')
  cleanup()
  show(<AttendancePage />, { ...hr(true), ...permissions(['attendance.view']), '/api/v1/employees/team': [] })
  await screen.findByText('Asha Nair')
  expect(screen.queryByRole('link', { name: 'Ask for extra work' })).toBeNull()
})

test('HR confirms the extra work of someone without a sign-in', async () => {
  const waiting = day(`${month}-02`, { extraWork: [extra({ forHr: true })] })
  const calls = show(<AttendancePage />, {
    ...hr(true), '/api/v1/attendance/days': { canManage: true, total: 1, items: [waiting] }, 'POST /api/v1/attendance/extra-work/x1/decide': new Response(null, { status: 204 }),
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Day by day' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Confirm extra work' }))
  await waitFor(() => expect(calls.find((c) => c.path === '/api/v1/attendance/extra-work/x1/decide')?.body).toMatchObject({ approve: true }))
})

test('extra shifts, paid days off and long duties are counted in the month', async () => {
  const totals = hr(true)['/api/v1/attendance/totals'] as object[]
  show(<AttendancePage />, { ...hr(true), '/api/v1/attendance/totals': [{ ...totals[0], extraShiftsPending: 1, extraShiftsApproved: 2.5, extraOvertimeApprovedMinutes: 480, longDutyDays: 2, overLimitMinutes: 90, dayOffExtraPayMinutes: 240 }] })
  for (const text of ['1 extra shift waiting for approval', '2.5 extra shifts', 'extra shifts: 8h 00m overtime', '2 long duties', '1h 30m over the overtime limit, not counted', 'days off: 4h 00m with extra pay']) {
    expect(await screen.findByText(text)).toBeDefined()
  }
})

test('my attendance shows what I was asked to work, and counts confirmed overtime that was asked for', async () => {
  show(<MyAttendancePage />, {
    ...settings,
    '/api/v1/me/attendance': [day(`${month}-02`, { overtimeMinutes: 30, overtimeStatus: 'APPROVED', extraWork: [extra({ kind: 'OVERTIME', status: 'CONFIRMED', approvalStatus: 'APPROVED', overtimeMinutes: 120 })] })],
    '/api/v1/me/attendance/extra-work': [extra({ status: 'WAITING', state: 'PLANNED', approvalStatus: 'NONE' }), extra({ id: 'x3', status: 'DECLINED', state: 'PLANNED', approvalStatus: 'NONE' })],
  })
  const links = await screen.findAllByRole('link', { name: /Extra shift Night/ })
  expect(links).toHaveLength(1) // the declined one is over
  expect(links[0].textContent).toMatch(/Extra shift Night, .*31\/12\/2026 · 22:00 to 06:00 \(next day\)/)
  expect(links[0].getAttribute('href')).toBe('/me/extra-work?open=x1')
  expect(await screen.findByText('2h 30m')).toBeDefined()
})

test('the four new rules are saved: answering, late minutes, and what days off earn', async () => {
  const calls = show(<AttendanceRulesSetup />, {
    '/api/v1/companies/mine': { permissions: ['attendance.setup'], companies: [], modules: ['attendance', 'reports'] },
    '/api/v1/attendance/rules': rules,
    'PUT /api/v1/attendance/rules': new Response(null, { status: 204 }),
  })
  fireEvent.click(await screen.findByRole('checkbox', { name: /The person must accept/ }))
  fireEvent.click(screen.getByRole('checkbox', { name: /Late minutes are made up first/ }))
  expect(screen.queryByText(/Extra pay alone may not be enough/)).toBeNull()
  fireEvent.change(screen.getByLabelText('Work on a weekly off earns'), { target: { value: 'EXTRA_PAY' } })
  expect(screen.getByText(/Extra pay alone may not be enough/)).toBeDefined()
  fireEvent.change(screen.getByLabelText('Work on a holiday earns'), { target: { value: 'EMPLOYEE_CHOOSES' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({ extraWorkAnswer: false, overtimeLateFirst: true, weeklyOffBenefit: 'EXTRA_PAY', holidayBenefit: 'EMPLOYEE_CHOOSES' })
})

test('only a Company admin sees Unlock, and it asks for a reason first', async () => {
  const calls = show(<AttendanceRulesSetup />, {
    '/api/v1/companies/mine': { permissions: ['attendance.setup', 'attendance.lock'], companies: [], modules: ['attendance', 'reports'] },
    '/api/v1/attendance/rules': rules,
    '/api/v1/attendance/months': months(true),
    'POST /api/v1/attendance/months/unlock': new Response(null, { status: 204 }),
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Unlock' }))
  const unlock = screen.getAllByRole('button', { name: 'Unlock' }).at(-1) as HTMLButtonElement
  expect(unlock.disabled).toBe(true)
  fireEvent.change(screen.getByLabelText(/Reason for unlocking/), { target: { value: 'Payroll found a mistake' } })
  expect(unlock.disabled).toBe(false)
  fireEvent.click(unlock)
  await waitFor(() => expect(calls.some((c) => c.path === '/api/v1/attendance/months/unlock')).toBe(true))
  expect(calls.find((c) => c.path === '/api/v1/attendance/months/unlock')?.body).toMatchObject({ legalEntityId: 'le1', reason: 'Payroll found a mistake' })
})

test('an HR manager can lock a finished month but sees no Unlock', async () => {
  show(<AttendanceRulesSetup />, {
    '/api/v1/companies/mine': { permissions: ['attendance.setup', 'attendance.lock'], companies: [], modules: ['attendance', 'reports'] },
    '/api/v1/attendance/rules': rules,
    '/api/v1/attendance/months': months(false),
  })
  expect(await screen.findByText('Lock a month')).toBeDefined()
  await screen.findByText('Alpha Pvt')
  expect(screen.queryByRole('button', { name: 'Unlock' })).toBeNull()
  expect(screen.getAllByRole('button', { name: 'Lock' }).length).toBeGreaterThan(0)
})
