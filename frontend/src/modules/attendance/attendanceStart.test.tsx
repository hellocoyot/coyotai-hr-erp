import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import i18n from '../../i18n'
import { AttendanceStart } from './AttendanceStart'
import { blockedText, Refused, refusedText } from './refusal'
import { refusal } from './extraWork'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Call = { method: string; url: URL; body: unknown }
const alpha = { legalEntityId: 'le1', legalEntityName: 'Alpha Pvt', startsOn: null as string | null, version: -1 }

function show(starts: unknown[], replies: Record<string, () => Response>) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      calls.push({ method: request.method, url, body: request.method === 'GET' ? undefined : await request.clone().json() })
      if (url.pathname === '/api/v1/attendance/starts' && request.method === 'GET') return Response.json(starts)
      if (url.pathname === '/api/v1/company/settings') return Response.json({ dateFormat: 'DAY_MONTH_YEAR', timeFormat: 'H24' })
      return replies[`${request.method} ${url.pathname.split('/').pop()}`]?.() ?? new Response(null, { status: 404 })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <AttendanceStart />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return calls
}

const preview = (over: object) => () => Response.json({ emptiedDays: 0, emptiedPeople: 0, fills: false, ...over })
const done = () => new Response(null, { status: 204 })
const puts = (calls: Call[]) => calls.filter((c) => c.method === 'PUT')

test('a date that changes no saved day is saved at once', async () => {
  const calls = show([alpha], { 'GET preview': preview({}), 'PUT starts': done })
  const field = await screen.findByLabelText('First day')
  const save = screen.getByRole('button', { name: 'Save the date' }) as HTMLButtonElement
  expect(screen.getByText('Days before this date stay empty.')).toBeDefined()
  expect(save.disabled).toBe(true)
  fireEvent.change(field, { target: { value: '2026-12-15' } })
  fireEvent.click(save)
  await waitFor(() => expect(puts(calls)).toHaveLength(1))
  expect(puts(calls)[0].body).toEqual({ legalEntityId: 'le1', startsOn: '2026-12-15', version: -1 })
})

test('it says first how many saved days become empty, and Cancel puts the old date back', async () => {
  const calls = show([alpha], { 'GET preview': preview({ emptiedDays: 42, emptiedPeople: 7 }), 'PUT starts': done })
  const field = (await screen.findByLabelText('First day')) as HTMLInputElement
  fireEvent.change(field, { target: { value: '2026-12-15' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save the date' }))
  expect(await screen.findByText(/become empty: 42 \(people: 7\)/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
  expect(field.value).toBe('')
  expect(puts(calls)).toHaveLength(0)
  fireEvent.change(field, { target: { value: '2026-12-16' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save the date' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Yes, save the date' }))
  await waitFor(() => expect(puts(calls)[0]?.body).toMatchObject({ startsOn: '2026-12-16' }))
})

test('an earlier date and no date at all warn about the days that count again', async () => {
  const calls = show([{ ...alpha, startsOn: '2026-12-15', version: 0 }], { 'GET preview': preview({ fills: true }), 'PUT starts': done })
  const field = (await screen.findByLabelText('First day')) as HTMLInputElement
  await waitFor(() => expect(field.value).toBe('2026-12-15'))
  fireEvent.change(field, { target: { value: '2026-12-10' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save the date' }))
  expect(await screen.findByText(/from 10\/12\/2026 on count now. A working day without a punch becomes Absent/)).toBeDefined()
  fireEvent.change(field, { target: { value: '' } })
  expect(screen.queryByText(/becomes Absent/)).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Save the date' }))
  expect(await screen.findByText(/before 15\/12\/2026 count again/)).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Yes, save the date' }))
  await waitFor(() => expect(puts(calls)).toHaveLength(1))
  expect(puts(calls)[0].body).toEqual({ legalEntityId: 'le1', version: 0 })
})

test('a refusal names the people or the locked month', async () => {
  const no = (code: string, items: string[]) => () => Response.json({ code, items }, { status: 400 })
  show([alpha], { 'GET preview': no('start.approved', ['Asha Test, 2026-12-10']) })
  const send = async () => {
    fireEvent.change(await screen.findByLabelText('First day'), { target: { value: '2026-12-15' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save the date' }))
  }
  await send()
  expect(await screen.findByText('Asha Test, 2026-12-10')).toBeDefined()
  expect(screen.getByRole('alert').textContent).toContain('Choose an earlier date')
  cleanup()
  show([alpha], { 'GET preview': no('start.locked', ['2026-11-01']) })
  await send()
  expect((await screen.findByText(/2026/, { selector: 'span' })).textContent).toMatch(/November/)
})

test('with more than one legal company each has its own date', async () => {
  show([alpha, { ...alpha, legalEntityId: 'le2', legalEntityName: 'Beta LLC', startsOn: '2027-01-01', version: 0 }], {})
  expect(((await screen.findByLabelText('Beta LLC')) as HTMLInputElement).value).toBe('2027-01-01')
  expect((screen.getByLabelText('Alpha Pvt') as HTMLInputElement).value).toBe('')
})

test('a day before the start is refused with the date, wherever it is asked', () => {
  const error = new Refused({ code: 'attendance.not-started', items: ['2026-12-15'] })
  expect(refusedText(i18n.t, error, 'DAY_MONTH_NAME_YEAR')).toBe('Attendance starts on 15 Dec 2026.')
  expect(refusal(i18n.t, error, 'DAY_MONTH_YEAR')).toBe('Attendance starts on 15/12/2026.')
  expect(blockedText(i18n.t, 'attendance.not-started', '2026-12-15', 'DAY_MONTH_YEAR')).toBe('Attendance starts on 15/12/2026.')
  expect(refusedText(i18n.t, new Refused({ code: 'month.locked' }), 'DAY_MONTH_YEAR')).toContain('locked')
  expect(refusal(i18n.t, new Refused({ code: 'extra.short', items: ['30'] }), 'DAY_MONTH_YEAR')).toContain('30 minutes')
})
