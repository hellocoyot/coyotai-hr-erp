import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import i18next from 'i18next'
import { MemoryRouter } from 'react-router'
import { Toaster } from 'sonner'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import type { DayView } from '../attendance/attendanceValues'
import { dayTotals } from '../attendance/attendanceValues'
import { askBody, blankAsk, datesText, problemText, withDates } from './myLeaveValues'
import { MyLeavePage } from './MyLeavePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const ME = '/api/v1/me/leave'
type Sent = { method: string; path: string; body: unknown }

function show(replies: Record<string, unknown>) {
  const sent: Sent[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const key = `${request.method} ${new URL(request.url).pathname}`
      if (request.method !== 'GET') {
        const typed = await request.text()
        sent.push({ method: request.method, path: new URL(request.url).pathname, body: typed.startsWith('{') ? JSON.parse(typed) : undefined })
      }
      const found = replies[key]
      const reply = typeof found === 'function' ? found() : found
      if (reply instanceof Response) return reply.clone()
      return reply === undefined ? new Response(null, { status: request.method === 'GET' ? 404 : 204 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <MyLeavePage />
        <Toaster />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return sent
}

const balance = { yearStart: '2026-01-01', yearEnd: '2026-12-31', available: 7.5, credited: 11, taken: 2, waiting: 1.5, toCome: 1 }
const casual = { typeId: 'cl', name: 'Casual leave', paid: true, halfDays: true, balance }
const lop = { typeId: 'lop', name: 'Loss of pay', paid: false, halfDays: true }
const oneDay = { date: '2026-11-05', part: 'FULL', days: 1, between: false, cancelled: false }
const leave = (over = {}) => ({
  id: 'r1', leaveTypeId: 'cl', leaveType: 'Casual leave', from: '2026-11-05', to: '2026-11-06', fromPart: 'FULL', toPart: 'FULL', days: 2, reason: 'Family visit',
  status: 'WAITING', approvalRequestId: 'a1', documentNeeded: false, documentGiven: false, canGiveDocument: true, canCancel: false, cancelsAtOnce: false,
  dates: [oneDay, { ...oneDay, date: '2026-11-06' }], cancellations: [], enteredByHr: false, askedAt: '2026-11-02T08:00:00Z', ...over,
})
const plan = (over = {}) => ({ days: 1, dates: [oneDay], documentNeeded: false, years: [{ yearStart: '2026-01-01', days: 1, before: 7.5, after: 6.5 }], problemItems: [], broken: [], ...over })
const page = (requests: unknown[], more = {}) => ({ [`GET ${ME}/kinds`]: [casual, lop], [`GET ${ME}/requests`]: requests, ...more })

test('balances are on top and open their lines; leave without a balance has no card', async () => {
  show(page([], { [`GET ${ME}/kinds/cl/lines`]: [{ date: '2026-11-05', kind: 'TAKEN', days: -2 }, { date: '2026-11-01', kind: 'CREDIT', days: 1 }] }))
  const card = await screen.findByRole('button', { name: /Casual leave.*7\.5 left.*2 days taken.*1\.5 days waiting.*1 day still to come/ })
  expect(screen.queryByText('Loss of pay')).toBeNull()
  expect(screen.getByText('You have not asked for any leave yet.')).toBeDefined()
  fireEvent.click(card)
  const lines = within(await screen.findByRole('dialog', { name: 'Casual leave: this year' }))
  expect(await lines.findByText('Leave taken')).toBeDefined()
  expect(lines.getByText('−2')).toBeDefined()
  expect(lines.getByText('+1')).toBeDefined()
})

test('asking shows what it takes, and sends the half day', async () => {
  const sent = show(page([], { [`POST ${ME}/preview`]: plan(), [`POST ${ME}/requests`]: { id: 'r9' } }))
  fireEvent.click(await screen.findByRole('button', { name: 'Ask for leave' }))
  fireEvent.click(screen.getByRole('button', { name: 'Send for approval' }))
  expect((await screen.findByRole('alert')).textContent).toBe('You cannot take this kind of leave on these days.')
  fireEvent.change(screen.getByLabelText('Kind of leave'), { target: { value: 'cl' } })
  fireEvent.change(screen.getByLabelText('First day'), { target: { value: '2026-11-05' } })
  expect((screen.getByLabelText('Last day') as HTMLInputElement).value).toBe('2026-11-05')
  fireEvent.change(screen.getByLabelText('How much of the day'), { target: { value: 'FIRST' } })
  expect(await screen.findByText('6.5 days left afterwards.')).toBeDefined()
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'Family visit' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send for approval' }))
  expect(await screen.findByText('Your leave request was sent.')).toBeDefined()
  expect(sent.find((s) => s.path === `${ME}/requests`)?.body).toEqual({
    leaveTypeId: 'cl', from: '2026-11-05', to: '2026-11-05', fromPart: 'FIRST', toPart: 'FIRST', reason: 'Family visit',
  })
})

test('a request that is not possible says why and cannot be sent', async () => {
  show(page([], { [`POST ${ME}/preview`]: plan({ problem: 'leave.balance', problemItems: ['2026-11-28'], years: [] }) }))
  fireEvent.click(await screen.findByRole('button', { name: 'Ask for leave' }))
  fireEvent.change(screen.getByLabelText('Kind of leave'), { target: { value: 'cl' } })
  fireEvent.change(screen.getByLabelText('First day'), { target: { value: '2026-11-05' } })
  expect(await screen.findByText(/There are not enough days for 28\/11\/2026/)).toBeDefined()
  expect((screen.getByRole('button', { name: 'Send for approval' }) as HTMLButtonElement).disabled).toBe(true)
})

test('a request that was sent back is changed', async () => {
  const sent = show(page([leave({ status: 'SENT_BACK' })], { [`POST ${ME}/preview`]: plan() }))
  fireEvent.click(await screen.findByRole('button', { name: 'Casual leave' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Change and send again' }))
  expect((await screen.findByLabelText('Reason') as HTMLTextAreaElement).value).toBe('Family visit')
  fireEvent.change(screen.getByLabelText('Last day'), { target: { value: '2026-11-07' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send again' }))
  await waitFor(() => expect(sent.find((s) => s.method === 'PUT')).toMatchObject({ path: `${ME}/requests/r1`, body: { from: '2026-11-05', to: '2026-11-07' } }))
})

test('days of an approved leave are cancelled, and a missing document is marked', async () => {
  const sent = show(page([leave({ status: 'APPROVED', canCancel: true, documentNeeded: true })], { [`POST ${ME}/requests/r1/cancel`]: { done: false } }))
  expect(await screen.findByText('Document missing')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Casual leave' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Cancel leave' }))
  expect(screen.getByText('The leave has begun, so your reporting manager decides.')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Cancel these days' }))
  expect((await screen.findByRole('alert')).textContent).toBe('Write a reason of 3 to 500 letters.')
  fireEvent.change(screen.getByLabelText('First day'), { target: { value: '2026-11-06' } })
  fireEvent.change(screen.getByLabelText('Why?'), { target: { value: 'Back early' } })
  fireEvent.click(screen.getByRole('button', { name: 'Cancel these days' }))
  expect(await screen.findByText('Your manager was asked to cancel these days.')).toBeDefined()
  expect(sent[0].body).toEqual({ from: '2026-11-06', to: '2026-11-06', reason: 'Back early' })
})

test('cancelling the whole leave at once leaves the page standing', async () => {
  let done = false
  const approved = leave({ status: 'APPROVED', canCancel: true, cancelsAtOnce: true })
  const gone = leave({ status: 'CANCELLED', days: 0, dates: approved.dates.map((d) => ({ ...d, cancelled: true })) })
  show({
    ...page([]),
    [`GET ${ME}/requests`]: () => [done ? gone : approved],
    [`POST ${ME}/requests/r1/cancel`]: () => {
      done = true
      return { done: true }
    },
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Casual leave' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Cancel leave' }))
  fireEvent.change(screen.getByLabelText('Why?'), { target: { value: 'Plans changed' } })
  fireEvent.click(screen.getByRole('button', { name: 'Cancel these days' }))
  expect(await screen.findByText('The days were cancelled.')).toBeDefined()
  expect((await screen.findAllByText('Cancelled')).length).toBe(2) // in the list and in the open request
  expect(screen.queryByRole('button', { name: 'Cancel leave' })).toBeNull()
})

test('someone without a policy is told to ask HR', async () => {
  show({ [`GET ${ME}/kinds`]: [], [`GET ${ME}/requests`]: [] })
  expect(await screen.findByText('No leave policy covers you yet. Please ask HR.')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Ask for leave' })).toBeNull()
})

test('halves follow the dates', () => {
  const one = withDates({ ...blankAsk(), leaveTypeId: 'cl' }, { from: '2026-11-05' })
  expect(one).toMatchObject({ from: '2026-11-05', to: '2026-11-05' })
  // A first half does not fit several days any more.
  const several = withDates({ ...one, fromPart: 'FIRST', toPart: 'FIRST' }, { to: '2026-11-07' })
  expect(several).toMatchObject({ to: '2026-11-07', fromPart: 'FULL', toPart: 'FULL' })
  expect(withDates({ ...several, fromPart: 'SECOND' }, { to: '2026-11-08' }).fromPart).toBe('SECOND')
  expect(withDates(several, { from: '2026-11-10' }).to).toBe('2026-11-10')
  expect(askBody({ ...one, fromPart: 'FIRST', toPart: 'FIRST' }, false)?.fromPart).toBe('FULL')
  expect(askBody(blankAsk(), true)).toBeNull()
})

test('dates and refusals in words', () => {
  const t = i18next.t
  expect(datesText(t, { from: '2026-11-05', to: '2026-11-05', fromPart: 'SECOND', toPart: 'SECOND' }, 'DAY_MONTH_YEAR')).toBe('Thu 05/11/2026 (second half)')
  expect(problemText(t, 'leave.max-days', ['3'], 'DAY_MONTH_YEAR')).toContain('at most 3 days at a time')
  expect(problemText(t, 'leave.too-late', ['0'], 'DAY_MONTH_YEAR')).toContain('before it begins')
  expect(problemText(t, 'leave.too-late', ['7'], 'DAY_MONTH_YEAR')).toContain('up to 7 days after it ends')
  expect(problemText(t, 'month.locked', [], 'DAY_MONTH_YEAR')).toContain('locked')
})

test('a month counts half days of leave as the server does', () => {
  const day = (status: string, paidLeaveDays = 0, unpaidLeaveDays = 0) => ({ status, paidLeaveDays, unpaidLeaveDays }) as DayView
  expect(dayTotals([day('PRESENT'), day('PRESENT', 0.5), day('HALF_DAY', 0, 0.5), day('HALF_DAY'), day('ABSENT'), day('ON_LEAVE', 1), day('WEEKLY_OFF')])).toEqual({
    present: 1, half: 2, absent: 1.5, leave: 2,
  })
})

test('a comp off shows what is still to use and until when', async () => {
  const earned = [
    { worked: '2026-12-06', days: 1, until: '2027-02-04', used: 0, left: 1, expired: false, byHr: false },
    { worked: '2026-11-22', days: 1, until: '2027-01-21', used: 0.5, left: 0.5, expired: false, byHr: true },
    { worked: '2026-08-02', days: 1, until: '2026-10-01', used: 0, left: 1, expired: true, byHr: false },
  ]
  const compOff = { typeId: 'co', name: 'Comp off', paid: true, halfDays: true, earned, balance: { available: 1.5, credited: 3, taken: 0.5, waiting: 0, toCome: 0, expiring: 0.5, expiringOn: '2027-01-21' } }
  show(page([], {
    [`GET ${ME}/kinds`]: [compOff],
    [`GET ${ME}/kinds/co/lines`]: [{ date: '2026-10-02', kind: 'EXPIRED', days: -1 }, { date: '2026-11-22', kind: 'GIVEN', days: 1, usableUntil: '2027-01-21', note: 'Stock taking' }],
  }))
  fireEvent.click(await screen.findByRole('button', { name: /Comp off.*1\.5 left.*Use 0\.5 days by 21\/01\/2027/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Comp off' }))
  const usable = within(sheet.getByRole('region', { name: 'Still to use' })).getAllByRole('listitem')
  expect(usable.map((l) => l.textContent)).toEqual(['Use 0.5 days by 21/01/2027', 'Use 1 day by 04/02/2027'])
  expect(await sheet.findByText('Not used in time')).toBeDefined()
  expect(sheet.getByText('Can be used up to 21/01/2027')).toBeDefined()
})

test('who is away shows colleagues by day, by name only', async () => {
  const quiet = { weeklyOff: false, half: false, people: [] }
  show(page([], {
    [`GET ${ME}/away`]: { month: '2026-12-01', department: 'Nursing', branch: 'Kochi', days: [
      { ...quiet, date: '2026-12-01' },
      { ...quiet, date: '2026-12-02', people: [{ name: 'Bela Das', half: true }, { name: 'Chitra Rao', half: false }] },
      { ...quiet, date: '2026-12-25', holiday: 'Christmas' },
    ] },
  }))
  fireEvent.click(await screen.findByRole('button', { name: 'Who is away' }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Who is away' }))
  expect(await sheet.findByText('Nursing, Kochi. Approved leave only.')).toBeDefined()
  expect(sheet.getAllByRole('listitem').map((l) => l.textContent)).toEqual(['Wed 02/12/2026Bela Das · Half dayChitra Rao', 'Fri 25/12/2026Christmas'])
})
