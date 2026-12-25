import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { CorrectionForm } from './CorrectionForm'
import { DayActions } from './DayActions'
import { blankCorrection, correctionBody, correctionProblem, dateOfTime } from './correctionValues'
import type { DayView } from './attendanceValues'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Call = { method: string; path: string; body: unknown }

function show(page: React.ReactNode, replies: Record<string, unknown>) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      const body = request.method === 'GET' ? undefined : await request.clone().json().catch(() => undefined)
      calls.push({ method: request.method, path: url.pathname, body })
      const reply = replies[`${request.method} ${url.pathname}`]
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

const forDay = { date: '2026-12-01', punches: [{ id: 'p1', kind: 'IN', time: '09:00', nextDay: false, dayBefore: false }], canRegularize: true, hasMarks: false, status: 'MISSING_PUNCH' }

test('a request needs something to do and a reason, and a regularization carries no punches', () => {
  const v = blankCorrection('2026-12-01')
  expect(correctionProblem(v)).toBe('error.correction.nothing')
  expect(correctionProblem({ ...v, add: [{ kind: 'OUT', time: '' }] })).toBe('error.correction.fields')
  expect(correctionProblem({ ...v, remove: ['p1'], reason: 'short' })).toBe('error.correction.reason')
  const body = correctionBody({ ...v, type: 'REGULARIZATION', effect: 'PRESENT', reason: ' Client visit all day ', remove: ['p1'] })
  expect(body).toMatchObject({ effect: 'PRESENT', reason: 'Client visit all day', add: [], remove: [] })
})

test('adding a forgotten punch sends it for approval', async () => {
  const close = vi.fn()
  const calls = show(<CorrectionForm date="2026-12-01" close={close} />, {
    'GET /api/v1/me/corrections/day': forDay,
    'POST /api/v1/me/corrections': { id: 'c1' },
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Add a punch' }))
  fireEvent.change(screen.getByLabelText('Time'), { target: { value: '18:00' } })
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'I forgot to punch out' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send for approval' }))
  await waitFor(() => expect(close).toHaveBeenCalled())
  expect(calls.find((c) => c.method === 'POST')?.body).toMatchObject({ date: '2026-12-01', type: 'CORRECTION', add: [{ kind: 'OUT', time: '18:00' }], remove: [] })
})

test('the date of a time is picked from the shift and shown beside it', async () => {
  const at = (kind: 'IN' | 'OUT', time: string) => ({ kind, time })
  const night = { date: '2026-12-31', nextMorningUntil: '05:59', outNextMorningUntil: '10:00' }
  expect(dateOfTime(night, at('OUT', '10:00'))).toBe('2027-01-01')
  expect(dateOfTime(night, at('OUT', '10:01'))).toBe('2026-12-31')
  expect(dateOfTime(night, at('IN', '05:59'))).toBe('2027-01-01')
  expect(dateOfTime(night, at('IN', '06:00'))).toBe('2026-12-31')
  expect(dateOfTime(night, at('IN', '22:00'))).toBe('2026-12-31')
  // A day or evening shift: only a punch-out can be after midnight.
  const evening = { date: '2026-12-31', outNextMorningUntil: '05:00' }
  expect(dateOfTime(evening, at('OUT', '00:15'))).toBe('2027-01-01')
  expect(dateOfTime(evening, at('OUT', '23:00'))).toBe('2026-12-31')
  expect(dateOfTime(evening, at('IN', '04:00'))).toBe('2026-12-31')
  // A shift that starts at midnight: a punch-in may be the evening before.
  const midnight = { date: '2026-12-31', inEveningBeforeFrom: '22:00' }
  expect(dateOfTime(midnight, at('IN', '23:50'))).toBe('2026-12-30')
  expect(dateOfTime(midnight, at('IN', '00:10'))).toBe('2026-12-31')
  expect(dateOfTime(midnight, at('OUT', '08:00'))).toBe('2026-12-31')
  expect(dateOfTime(midnight, at('OUT', '23:50'))).toBe('2026-12-31')
  const close = vi.fn()
  const calls = show(<CorrectionForm date="2026-12-01" close={close} />, {
    'GET /api/v1/me/corrections/day': { ...forDay, nextMorningUntil: '10:00', outNextMorningUntil: '10:00' },
    'POST /api/v1/me/corrections': { id: 'c1' },
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Add a punch' }))
  expect(screen.queryByText(/ on \d\d\/12\/2026/)).toBeNull()
  fireEvent.change(screen.getByLabelText('Time'), { target: { value: '22:00' } })
  expect(screen.getByText('22:00 on 01/12/2026')).toBeDefined()
  fireEvent.change(screen.getByLabelText('Time'), { target: { value: '06:00' } })
  expect(screen.getByText('06:00 on 02/12/2026')).toBeDefined()
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'I forgot to punch out' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send for approval' }))
  await waitFor(() => expect(close).toHaveBeenCalled())
  expect((calls.find((c) => c.method === 'POST')?.body as { add: unknown }).add).toEqual([{ kind: 'OUT', time: '06:00' }])
})

test('a morning punch-out alone on a weekly off says what to add', async () => {
  show(<CorrectionForm date="2026-12-01" close={() => {}} />, {
    'GET /api/v1/me/corrections/day': { ...forDay, punches: [], status: 'WEEKLY_OFF', canRegularize: false, nextMorningUntil: '10:00', outNextMorningUntil: '10:00' },
    'POST /api/v1/me/corrections': Response.json({ code: 'correction.off-night-in' }, { status: 400 }),
  })
  fireEvent.click(await screen.findByRole('button', { name: 'Add a punch' }))
  fireEvent.change(screen.getByLabelText('Time'), { target: { value: '06:00' } })
  fireEvent.change(screen.getByLabelText('Reason'), { target: { value: 'I forgot to punch out' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send for approval' }))
  expect(await screen.findByText('This was your day off. Add the punch-in too.')).toBeDefined()
})

test('a waiting request can only be withdrawn', async () => {
  show(<CorrectionForm date="2026-12-01" close={() => {}} />, {
    'GET /api/v1/me/corrections/day': { ...forDay, open: { id: 'c1', date: '2026-12-01', type: 'CORRECTION', reason: 'I forgot to punch out', status: 'PENDING', add: [], remove: [] } },
  })
  expect(await screen.findByRole('button', { name: 'Withdraw' })).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Send for approval' })).toBeNull()
})

test('HR marks a missing punch absent with a reason', async () => {
  const day = { employeeId: 'e1', date: '2026-12-01', status: 'MISSING_PUNCH', extraShifts: [] as unknown } as DayView
  const calls = show(<DayActions day={day} canManage />, { 'POST /api/v1/attendance/days/absent': new Response(null, { status: 204 }) })
  fireEvent.click(screen.getByRole('button', { name: 'Mark absent' }))
  fireEvent.change(screen.getByLabelText('Why is this day absent?'), { target: { value: 'Did not return' } })
  fireEvent.click(screen.getByRole('button', { name: 'Mark absent' }))
  await waitFor(() => expect(calls[0]?.body).toMatchObject({ employeeId: 'e1', date: '2026-12-01', reason: 'Did not return' }))
})
