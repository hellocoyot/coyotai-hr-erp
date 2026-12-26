import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { HolidaySetup } from './HolidaySetup'
import { MyTimePage } from './MyTimePage'
import { PersonalTimeCards } from './PersonalTimeCards'
import { ShiftCard } from './ShiftCard'
import { ShiftForm } from './ShiftForm'
import { ShiftSetup } from './ShiftSetup'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

/** Renders a page with the server's answers replaced; anything not listed is "not found". Returns what was asked. */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  const calls: { method: string; body?: unknown }[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      calls.push({ method: request.method, body: request.method === 'GET' ? undefined : await request.clone().json() })
      const reply = replies[`${request.method} ${path}`] ?? replies[path]
      if (reply instanceof Response) return reply
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return calls
}

const shift = (over: Record<string, unknown>) => ({
  id: 's1', version: 0, name: 'General', code: 'G', flexible: false, startTime: '09:00:00', endTime: '18:00:00', crossesMidnight: false,
  breakMinutes: 60, fullDayMinutes: 480, halfDayMinutes: 240, lateGraceMinutes: 10, earlyGraceMinutes: 5, active: true, ...over,
})

const branches = { items: [{ id: 'b1', version: 0, active: true, name: 'Kochi' }], total: 1 }

test('shifts show their times, a night shift says it ends the next day, and each branch has a default picker', async () => {
  show(<ShiftSetup />, {
    '/api/v1/shifts': [shift({}), shift({ id: 's2', name: 'Night', code: 'N', startTime: '22:00:00', endTime: '06:00:00', crossesMidnight: true, fullDayMinutes: 450, halfDayMinutes: 225, breakMinutes: 30 })],
    '/api/v1/shifts/branch-defaults': [{ locationId: 'b1', shiftId: 's1' }],
    '/api/v1/organization/branches': branches,
    '/api/v1/organization/departments': { items: [], total: 0 },
    '/api/v1/organization/legal-entities': { items: [], total: 0 },
    '/api/v1/organization/lists/designations': { items: [], total: 0 },
    '/api/v1/organization/lists/grades': { items: [], total: 0 },
    '/api/v1/organization/lists/employee_categories': { items: [], total: 0 },
    '/api/v1/organization/lists/employment_types': { items: [], total: 0 },
  })
  expect(await screen.findByText('09:00–18:00')).toBeDefined()
  expect(screen.getByText('22:00–06:00 (ends next day)')).toBeDefined()
  expect(screen.getByText(/Full day 7.5 h · half day 3.75 h · break 30 min · grace 10 min late, 5 min early/)).toBeDefined()
  const picker = (await screen.findByRole('combobox', { name: 'Kochi' })) as HTMLSelectElement
  expect(picker.value).toBe('s1')
  expect(within(picker).getByRole('option', { name: /Night/ })).toBeDefined()
})

test('the shift form warns about a full day nobody can reach, and saving still works', async () => {
  const close = vi.fn()
  show(<ShiftForm mode={{ kind: 'add' }} close={close} />, { '/api/v1/shifts': { id: 's9' } })
  expect(screen.queryByText(/never get a full day/)).toBeNull()
  fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'Nine to five' } })
  fireEvent.change(screen.getByLabelText('Short code *'), { target: { value: 'N5' } })
  fireEvent.change(screen.getByLabelText('Ends at'), { target: { value: '17:00' } })
  expect(screen.getByText(/gives 7 hours of work after the break, but a full day needs 8/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(close).toHaveBeenCalled())
})

test('the shift form says how late someone can come before it becomes a Half day', async () => {
  show(<ShiftForm mode={{ kind: 'add' }} close={() => {}} />, { '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H12' } })
  expect(await screen.findByText(/comes by 9:10 AM and leaves on time gets a full day. From 9:11 AM it becomes a Half day/)).toBeDefined()
  fireEvent.change(screen.getByLabelText('Hours for a full day'), { target: { value: '7' } })
  expect(screen.getByText(/comes by 10:00 AM .* From 10:01 AM/)).toBeDefined()
  // Not together with the warning, and not for flexible hours.
  fireEvent.change(screen.getByLabelText('Hours for a full day'), { target: { value: '9' } })
  expect(screen.queryByText(/leaves on time gets a full day/)).toBeNull()
  expect(screen.getByText(/never get a full day/)).toBeDefined()
})

test('the shift form says that a break of 0 counts as working time', () => {
  show(<ShiftForm mode={{ kind: 'add' }} close={() => {}} />, {})
  const field = screen.getByLabelText('Unpaid break (minutes)')
  const note = screen.getByText('Enter 0 if the break counts as working time.')
  expect(field.getAttribute('aria-describedby')).toBe(note.id)
})

test('a sample calendar is marked SAMPLE and can be confirmed', async () => {
  show(<HolidaySetup />, {
    '/api/v1/holiday-calendars': [
      { id: 'c1', version: 0, name: 'India national days', year: 2026, country: 'IN', optionalLimit: 2, sample: true, active: true, holidayCount: 4, branchIds: ['b1'] },
      { id: 'c2', version: 0, name: 'Kochi 2026', year: 2026, optionalLimit: 2, sample: false, active: true, holidayCount: 12, branchIds: [] },
    ],
    '/api/v1/organization/branches': branches,
    '/api/v1/organization/departments': { items: [], total: 0 },
    '/api/v1/organization/legal-entities': { items: [], total: 0 },
    '/api/v1/organization/lists/designations': { items: [], total: 0 },
    '/api/v1/organization/lists/grades': { items: [], total: 0 },
    '/api/v1/organization/lists/employee_categories': { items: [], total: 0 },
    '/api/v1/organization/lists/employment_types': { items: [], total: 0 },
  })
  expect(await screen.findByText('SAMPLE')).toBeDefined()
  expect(screen.getAllByRole('button', { name: 'Confirm list' })).toHaveLength(1)
  expect(screen.getByText(/4 holidays · 2 optional a person/)).toBeDefined()
  expect(screen.getByText(/No branch follows it yet/)).toBeDefined()
  expect(screen.getAllByRole('button', { name: 'Copy to 2027' })).toHaveLength(2)
})

test('the shift card says where the shift comes from and only shows the change button to HR', async () => {
  const reply = (canAssign: boolean) => ({
    '/api/v1/employees/e1/shifts': {
      history: [{ validFrom: '2026-01-01', shiftId: 's1', shiftName: 'General' }, { validFrom: '2026-12-20' }],
      current: { id: 's1', name: 'General', flexible: false, startTime: '09:00:00', endTime: '18:00:00' },
      source: 'BRANCH_DEFAULT',
      canAssign,
    },
    '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR' },
  })
  show(<ShiftCard employeeId="e1" name="Asha Nair" />, reply(false))
  expect(await screen.findByText("The branch's default shift")).toBeDefined()
  expect(screen.getByText('General · 09:00–18:00')).toBeDefined()
  expect(screen.getByText(/Branch default shift$/)).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Change shift' })).toBeNull()
  cleanup()
  show(<ShiftCard employeeId="e1" name="Asha Nair" />, reply(true))
  expect(await screen.findByRole('button', { name: 'Change shift' })).toBeDefined()
})

const workingTime = (over: object = {}) => ({
  weeklyOffs: [{ dayOfWeek: 7, weeks: [1, 2, 3, 4, 5], halfDay: false }], ownWeeklyOffs: false, weeklyOffHistory: [], punchNeeded: true, punchingHistory: [], canChange: true, ...over,
})

test('HR gives a person weekly offs of their own from a date, or the branch\'s again', async () => {
  const path = '/api/v1/employees/e1/working-time'
  const calls = show(<PersonalTimeCards employeeId="e1" name="Asha Nair" />, { [path]: workingTime(), [`PUT ${path}/weekly-offs`]: new Response(null, { status: 204 }) })
  expect(await screen.findByText("The branch's weekly offs")).toBeDefined()
  expect(screen.getByText('Sunday')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Change weekly offs' }))
  // It starts with what counts today; Sunday becomes a working day and Wednesday the day off.
  fireEvent.change(await screen.findByLabelText('Sunday'), { target: { value: '' } })
  fireEvent.change(screen.getByLabelText('Wednesday'), { target: { value: 'full' } })
  fireEvent.change(screen.getByLabelText(/Starts on/), { target: { value: '2027-01-04' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({ weeklyOffs: [{ dayOfWeek: 3, halfDay: false, weeks: [1, 2, 3, 4, 5] }], validFrom: '2027-01-04' })
  cleanup()
  const history = [{ validFrom: '2026-12-28', own: true, weeklyOffs: [{ dayOfWeek: 3, weeks: [1, 3], halfDay: true }] }]
  const again = show(<PersonalTimeCards employeeId="e1" name="Asha Nair" />, { [path]: workingTime({ ownWeeklyOffs: true, weeklyOffs: history[0].weeklyOffs, weeklyOffHistory: history }), [`PUT ${path}/weekly-offs`]: new Response(null, { status: 204 }) })
  expect(await screen.findByText(/^From 28.*: Wednesday \(1, 3\) Half day off$/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Change weekly offs' }))
  fireEvent.change(await screen.findByLabelText('Which weekly offs count'), { target: { value: 'branch' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(again.some((c) => c.method === 'PUT')).toBe(true))
  expect(again.find((c) => c.method === 'PUT')?.body).not.toHaveProperty('weeklyOffs')
})

test('HR says that a person does not need to punch; others only see it', async () => {
  const path = '/api/v1/employees/e1/working-time'
  const calls = show(<PersonalTimeCards employeeId="e1" name="Asha Nair" />, { [path]: workingTime(), [`PUT ${path}/punching`]: new Response(null, { status: 204 }) })
  expect(await screen.findByText('Needs to punch')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Change punching' }))
  fireEvent.click(await screen.findByRole('checkbox', { name: /Does not need to punch/ }))
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true))
  expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({ punchNeeded: false })
  cleanup()
  show(<PersonalTimeCards employeeId="e1" name="Asha Nair" />, { [path]: workingTime({ punchNeeded: false, canChange: false }) })
  expect(await screen.findByText('Does not need to punch')).toBeDefined()
  expect(screen.queryByRole('button')).toBeNull()
})

test('the shift card is left out for a person who may not see shifts', async () => {
  show(<ShiftCard employeeId="e1" name="Asha Nair" />, {})
  await new Promise((resolve) => setTimeout(resolve, 50))
  expect(screen.queryByText('Shift')).toBeNull()
})

/** Me → Holidays and time on 10 December 2026, for a night shift with some Saturdays and all Sundays off. */
const showTime = (holidays: { date: string; name: string; optional: boolean; onWeeklyOff: boolean; picked?: boolean; canChange?: boolean }[]) => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-10T12:00:00') })
  show(<MyTimePage />, {
    '/api/v1/me/time': {
      year: 2026,
      branchName: 'Kochi',
      shift: { id: 's1', name: 'Night', flexible: false, startTime: '22:00:00', endTime: '06:00:00', crossesMidnight: true, breakMinutes: 30, fullDayMinutes: 450, halfDayMinutes: 225, lateGraceMinutes: 10, earlyGraceMinutes: 5 },
      shiftSource: 'OWN',
      weeklyOffs: [{ dayOfWeek: 7, weeks: [1, 2, 3, 4, 5], halfDay: false }, { dayOfWeek: 6, weeks: [2, 4], halfDay: true }],
      calendarName: 'Kochi calendar',
      optionalLimit: 2,
      optionalPicked: holidays.filter((h) => h.picked).length,
      holidays,
    },
    '/api/v1/company/settings': { dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H12' },
  })
}

test('my time shows the shift, every day of the week and the holidays with the optional ones marked', async () => {
  showTime([
    { date: '2026-12-24', name: 'Christmas Eve', optional: true, onWeeklyOff: false },
    { date: '2026-12-27', name: 'Sunday festival', optional: false, onWeeklyOff: true },
  ])
  expect(await screen.findByText('Night')).toBeDefined()
  expect(await screen.findByText('10:00 PM')).toBeDefined()
  expect(screen.getByText('6:00 AM')).toBeDefined()
  expect(screen.getByText('Ends the next day')).toBeDefined()
  expect(screen.getAllByText('Working day')).toHaveLength(5)
  expect(screen.getByText('Sunday').closest('li')?.textContent).toBe('SundayDay off · every week')
  expect(screen.getByText('Saturday').closest('li')?.textContent).toBe('SaturdayHalf day off · weeks 2, 4')
  expect(screen.getByText('Christmas Eve')).toBeDefined()
  expect(screen.getByText('Optional')).toBeDefined()
  expect(screen.getByText('Weekly off anyway')).toBeDefined()
  expect(screen.getByText(/^0 of 2 optional holidays picked/)).toBeDefined()
})

test('the next holiday skips past and optional ones, and the holidays still to come stand above the past ones', async () => {
  showTime([
    { date: '2026-08-15', name: 'Independence Day', optional: false, onWeeklyOff: false },
    { date: '2026-12-11', name: 'Optional feast', optional: true, onWeeklyOff: false },
    { date: '2026-12-25', name: 'Christmas', optional: false, onWeeklyOff: false },
  ])
  const next = await screen.findByTestId('next-holiday')
  expect(within(next).getByText('Christmas')).toBeDefined()
  expect(within(next).getByText('In 15 days')).toBeDefined()
  const [coming, past] = ['Still to come', 'Already past'].map((name) => screen.getByRole('region', { name }))
  expect(within(coming).getAllByRole('listitem')).toHaveLength(2)
  expect(within(past).getByText('Independence Day')).toBeDefined()
  expect(coming.compareDocumentPosition(past) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
})

test('an optional holiday is picked and undone in the list, and a picked one can be the next holiday', async () => {
  showTime([
    { date: '2026-12-11', name: 'Optional feast', optional: true, onWeeklyOff: false, picked: true, canChange: true },
    { date: '2026-12-18', name: 'Second feast', optional: true, onWeeklyOff: false, picked: false, canChange: true },
    { date: '2026-12-25', name: 'Christmas', optional: false, onWeeklyOff: false },
  ])
  expect(within(await screen.findByTestId('next-holiday')).getByText('Optional feast')).toBeDefined()
  expect(screen.getByText(/^1 of 2 optional holidays picked/)).toBeDefined()
  expect(screen.getAllByText('Picked')).toHaveLength(1)
  const asked = () => vi.mocked(fetch).mock.calls.map(([r]) => r as Request).filter((r) => r.method !== 'GET').map((r) => `${r.method} ${new URL(r.url).pathname}`)
  fireEvent.click(screen.getByRole('button', { name: 'Pick Second feast' }))
  await waitFor(() => expect(asked()).toContain('PUT /api/v1/me/time/optional-holidays/2026-12-18'))
  await waitFor(() => expect((screen.getByRole('button', { name: 'Undo Optional feast' }) as HTMLButtonElement).disabled).toBe(false))
  fireEvent.click(screen.getByRole('button', { name: 'Undo Optional feast' }))
  await waitFor(() => expect(asked()).toContain('DELETE /api/v1/me/time/optional-holidays/2026-12-11'))
})
