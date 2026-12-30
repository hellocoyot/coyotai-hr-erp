import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { DashboardPage } from './DashboardPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const person = (n: number, over: Record<string, unknown> = {}) => ({ employeeId: `e${n}`, name: `Person ${n}`, employeeNumber: `TST-${n}`, ...over })
const list = (items: unknown[], count = items.length) => ({ count, items })

const dashboard = (over: Record<string, unknown> = {}) => ({
  today: '2026-12-19',
  total: 12,
  active: 10,
  newJoinings: list([person(1, { date: '2026-12-10' })]),
  onProbation: list([]),
  birthdays: list([person(2, { date: '2027-01-05' })]),
  anniversaries: list([person(3, { date: '2026-12-25', number: 3 })]),
  renewals: list([]),
  onNotice: list([person(4, { number: 30 })]),
  pendingDocuments: 4,
  pendingApprovals: 2,
  byDepartment: [{ id: 'd1', name: 'Care', count: 8 }, { id: 'd2', name: 'Admin', count: 4 }],
  byBranch: [{ id: 'b1', name: 'Kochi', count: 12 }],
  ...over,
})

function show(replies: Record<string, unknown>) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const reply = replies[new URL(request.url).pathname]
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

test('the numbers and lists are shown, birthdays by day and month only', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  expect((await screen.findByTestId('card-total')).textContent).toContain('12')
  expect(screen.getByTestId('card-active').textContent).toContain('10')
  expect(screen.getByTestId('card-birthdays').textContent).toContain('05/01')
  expect(screen.getByTestId('card-birthdays').textContent).not.toContain('2027')
  expect(screen.getByTestId('card-anniversaries').textContent).toContain('3 years')
  expect(screen.getByTestId('card-onNotice').textContent).toContain('30 days of notice')
  expect(screen.getByTestId('card-onProbation').textContent).toContain('Nobody.')
  expect(screen.getByRole('link', { name: 'Person 2' }).getAttribute('href')).toBe('/people/employees/e2')
})

test('pending approvals link to the inbox and pending documents to the report; no documents card without the permission', async () => {
  show({ '/api/v1/dashboard/hr': dashboard(), '/api/v1/companies/mine': { companies: [], permissions: [], modules: ['reports'] } })
  expect(within(await screen.findByTestId('card-pendingApprovals')).getByRole('link').getAttribute('href')).toBe('/approvals')
  expect((await within(screen.getByTestId('card-pendingDocuments')).findByRole('link')).getAttribute('href')).toBe('/reports/pending-documents')
  cleanup()
  // Without the Reports module the number stays, with nowhere to go.
  show({ '/api/v1/dashboard/hr': dashboard(), '/api/v1/companies/mine': { companies: [], permissions: [], modules: [] } })
  await screen.findByTestId('card-pendingDocuments')
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(within(screen.getByTestId('card-pendingDocuments')).queryByRole('link')).toBeNull()
  cleanup()
  show({ '/api/v1/dashboard/hr': dashboard({ pendingDocuments: null }) })
  await screen.findByTestId('card-total')
  expect(screen.queryByTestId('card-pendingDocuments')).toBeNull()
})

test('the lists stand in named sections: follow-up first, then new people, then where people work', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  await screen.findByTestId('card-total')
  expect(screen.getAllByRole('region').map((r) => within(r).getByRole('heading', { level: 2 }).textContent)).toEqual(['Needs follow-up', 'New people and celebrations', 'Where people work'])
  const boxes = (name: string) => within(screen.getByRole('region', { name })).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)
  expect(boxes('Needs follow-up')).toEqual(['On probation', 'Contract renewals', 'Under notice period'])
  expect(boxes('New people and celebrations')).toEqual(['New joinings', 'Birthdays', 'Work anniversaries'])
  expect(screen.getByTestId('card-renewals').textContent).toContain('Next 60 days')
})

test('strength is shown as bars with the counts', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  expect(await screen.findByText('Employees by department')).toBeDefined()
  expect(screen.getByText('Care')).toBeDefined()
  expect(screen.getByText('Kochi')).toBeDefined()
})

test('a long list shows the first few names and the rest in a side panel', async () => {
  const many = Array.from({ length: 8 }, (_, i) => person(i + 10, { date: '2026-12-12' }))
  show({ '/api/v1/dashboard/hr': dashboard({ newJoinings: list(many) }) })
  const card = await screen.findByTestId('card-newJoinings')
  expect(within(card).getAllByRole('listitem')).toHaveLength(5)
  fireEvent.click(within(card).getByRole('button', { name: 'Show all (8)' }))
  expect(await screen.findByText('Person 17')).toBeDefined()
})

// ----- part 2: attendance and leave (step 2.8) -----

const SEES_ALL = { companies: [], permissions: ['employee.view', 'attendance.view', 'leave.view'], modules: ['dashboard', 'attendance', 'leave'] }
const month = { month: '2026-12-01', upTo: '2026-12-29', present: 210, halfDays: 4, absent: 7.5, leaveDays: 12.5, lateArrivals: 9, missingPunches: 3, overtimeMinutes: 330 }
const attendance = (over: Record<string, unknown> = {}) => ({ absentAfterMinutes: 30, absent: list([]), late: list([]), missingPunches: list([]), month, ...over })
const today = (over: Record<string, unknown> = {}, me: unknown = SEES_ALL) => ({
  '/api/v1/dashboard/hr': dashboard(),
  '/api/v1/companies/mine': me,
  '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H12' },
  '/api/v1/dashboard/attendance': attendance(),
  '/api/v1/dashboard/leave': list([]),
  ...over,
})
const asked = () => vi.mocked(fetch).mock.calls.map(([request]) => new URL((request as Request).url))
const card = async (name: string) => (await screen.findByTestId(`card-${name}`)).textContent

test('today shows who is on leave, absent, late and has missing punches, right under the numbers on top', async () => {
  show(
    today({
      '/api/v1/dashboard/attendance': attendance({
        absent: list([person(1, { shiftName: 'Day', expectedAt: '09:00:00', leaveWaiting: false }), person(2, { shiftName: 'Night', expectedAt: '21:00:00', leaveWaiting: true })]),
        late: list([person(3, { lateMinutes: 65 })]),
        missingPunches: list([person(4, { days: 1, lastDay: '2026-12-28' }), person(5, { days: 3, lastDay: '2026-12-22' })]),
      }),
      '/api/v1/dashboard/leave': list([person(6, { leave: [{ leaveType: 'Sick leave', part: 'FULL' }] }), person(7, { leave: [{ leaveType: 'Sick leave', part: 'FIRST' }, { leaveType: 'Casual leave', part: 'SECOND' }] })]),
    }),
  )
  expect(await card('absent')).toContain('No punch 30 minutes after the shift began')
  expect(await card('absent')).toContain('Person 1Day, from 9:00 AM')
  expect(await card('absent')).toContain('Person 2Night, from 9:00 PM · leave is waiting')
  expect(await card('late')).toContain('Person 3Late 1h 05m')
  expect(await card('missingPunches')).toContain('Person 428/12/2026')
  expect(await card('missingPunches')).toContain('Person 53 days, the last on 22/12/2026')
  expect(await card('onLeave')).toContain('Person 6Sick leave')
  expect(await card('onLeave')).toContain('Person 7Sick leave, first half, Casual leave, second half')
  expect(within(screen.getByTestId('card-absent')).getByRole('link', { name: 'Person 1' }).getAttribute('href')).toBe('/people/employees/e1')
  expect(screen.getAllByRole('region').map((r) => within(r).getByRole('heading', { level: 2 }).textContent).slice(0, 3)).toEqual(['Today', 'Attendance this month', 'Needs follow-up'])
  expect(within(screen.getByRole('region', { name: 'Today' })).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual(['On leave today', 'Absent today', 'Late today', 'Missing punches'])
})

test('the month so far has its numbers and a way to the Attendance page', async () => {
  show(today())
  const box = await screen.findByTestId('card-month')
  expect(box.textContent).toContain('01/12/2026 to 29/12/2026, everybody together')
  const numbers = within(box).getAllByRole('term').map((dt) => `${dt.textContent}: ${dt.nextElementSibling?.textContent}`)
  expect(numbers).toEqual(['Days present: 210', 'Half days: 4', 'Days absent: 7.5', 'Days of leave: 12.5', 'Late arrivals: 9', 'Missing punches: 3', 'Approved overtime: 5h 30m'])
  expect(within(box).getByRole('link', { name: 'Open Attendance' }).getAttribute('href')).toBe('/people/attendance')
  cleanup()
  // On the first day of a month there is nothing to add up yet.
  show(today({ '/api/v1/dashboard/attendance': attendance({ month: { ...month, upTo: null } }) }))
  expect(await card('month')).toContain('The month begins today.')
  expect(within(screen.getByTestId('card-month')).queryAllByRole('term')).toHaveLength(0)
})

test.each([
  ['Leave is off', { ...SEES_ALL, modules: ['dashboard', 'attendance'] }, ['absent', 'late', 'missingPunches', 'month'], ['onLeave'], '/api/v1/dashboard/leave'],
  ['Attendance is off', { ...SEES_ALL, modules: ['dashboard', 'leave'] }, ['onLeave'], ['absent', 'late', 'missingPunches', 'month'], '/api/v1/dashboard/attendance'],
  ['the role has no leave', { ...SEES_ALL, permissions: ['employee.view', 'attendance.view'] }, ['absent'], ['onLeave'], '/api/v1/dashboard/leave'],
])('when %s, only the other cards show and nothing is asked', async (_, me, there, gone, path) => {
  show(today({}, me))
  for (const name of there) await screen.findByTestId(`card-${name}`)
  for (const name of gone) expect(screen.queryByTestId(`card-${name}`)).toBeNull()
  expect(asked().map((u) => u.pathname)).not.toContain(path)
})

test('payroll and finance keep the dashboard they had', async () => {
  show(today({}, { ...SEES_ALL, permissions: ['employee.view'] }))
  await screen.findByTestId('card-total')
  await waitFor(() => expect(asked().map((u) => u.pathname)).toContain('/api/v1/companies/mine'))
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(screen.queryByRole('region', { name: 'Today' })).toBeNull()
  expect(asked().some((u) => /dashboard\/(attendance|leave)$/.test(u.pathname))).toBe(false)
})

test('the branch filter counts for the new cards too', async () => {
  const lists = Object.fromEntries(['designations', 'grades', 'employee_categories', 'employment_types'].map((kind) => [`/api/v1/organization/lists/${kind}`, { items: [] }]))
  const branches = { items: [{ id: 'b1', name: 'Kochi', active: true }] }
  show(today({ ...lists, '/api/v1/organization/departments': { items: [] }, '/api/v1/organization/legal-entities': { items: [] }, '/api/v1/organization/branches': branches }))
  await screen.findByTestId('card-month')
  fireEvent.change(await screen.findByLabelText('Branch'), { target: { value: 'b1' } })
  await waitFor(() => {
    for (const path of ['attendance', 'leave']) expect(asked().some((u) => u.pathname === `/api/v1/dashboard/${path}` && u.searchParams.get('branchId') === 'b1')).toBe(true)
  })
})

test('when the attendance numbers cannot be read, the rest of the dashboard stays', async () => {
  show(today({ '/api/v1/dashboard/attendance': undefined }))
  expect(await screen.findByRole('alert')).toBeDefined()
  expect(screen.getByTestId('card-onLeave')).toBeDefined()
  expect(screen.getByTestId('card-birthdays')).toBeDefined()
})
