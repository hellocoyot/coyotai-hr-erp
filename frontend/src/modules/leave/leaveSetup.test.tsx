import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { Toaster } from 'sonner'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { LeavePolicySetup } from './LeavePolicySetup'
import { LeaveTypeSetup } from './LeaveTypeSetup'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Sent = { method: string; path: string; body: unknown }

/** Renders a page with the server's answers replaced and returns what the page sends. Writes answer 204 unless listed as "METHOD path". */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  const sent: Sent[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      if (request.method === 'GET') return replies[path] === undefined ? new Response(null, { status: 404 }) : Response.json(replies[path])
      const typed = await request.text()
      sent.push({ method: request.method, path, body: typed ? JSON.parse(typed) : undefined })
      const reply = replies[`${request.method} ${path}`] as { status: number; body: unknown } | undefined
      return reply ? Response.json(reply.body, { status: reply.status }) : new Response(null, { status: 204 })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return sent
}

const type = (id: string, name: string, over = {}) => ({ id, version: 0, name, shortCode: id.toUpperCase(), kind: 'STANDARD', paid: true, active: true, inPolicies: false, ...over })
const types = [type('cl', 'Casual leave', { inPolicies: true }), type('sl', 'Sick leave'), type('lop', 'Loss of pay', { kind: 'LOSS_OF_PAY', paid: false })]
const everyone = { branchIds: [], employmentTypeIds: [], categoryIds: [], gradeIds: [] }
const policy = (id: string, name: string, over = {}) => ({
  id, version: 3, name, legalEntityId: 'e1', sample: false, active: true, startsOn: '2026-01-01', people: everyone, leaveTypes: ['Casual leave'], ...over,
})
const settings = { legalEntityId: 'e1', legalEntityName: 'Alpha Pvt', startMonth: 1, joinerRule: 'BY_15TH', yearStart: '2026-01-01', yearEnd: '2026-12-31', openFrom: '2026-01-01', noPolicies: false, hasTemplate: true }
const casual = {
  credit: 'MONTHLY', days: 12, usable: 'FIRST_DAY', minDays: 0.5, maxDays: 3, halfDays: true, noticeDays: 0, lateDays: 0, offsCount: false,
  belowZeroDays: 0, carryDays: 0, encashRest: false, encashOnExit: false,
}
const none = { items: [], total: 0 }
const base = {
  '/api/v1/leave-types': types,
  '/api/v1/leave-settings': [settings],
  '/api/v1/leave-policies': [policy('p1', 'Kochi staff', { sample: true, people: { ...everyone, branchIds: ['b1'] } }), policy('p2', 'Everyone else')],
  '/api/v1/leave-policies/coverage': { employees: 14, withoutPolicy: 2 },
  '/api/v1/leave-policies/p1': {
    policy: policy('p1', 'Kochi staff', { sample: true, people: { ...everyone, branchIds: ['b1'] } }),
    rules: [{ leaveTypeId: 'cl', validFrom: '2026-01-01', nextChange: '2027-01-01', rule: casual }],
    history: [
      { validFrom: '2027-01-01', kind: 'RULE_CHANGED', leaveType: 'Casual leave', changes: [{ field: 'days', from: '12', to: '8' }], by: 'Test Person', at: '2026-12-24T08:00:00Z' },
      { validFrom: '2026-01-01', kind: 'STARTED', changes: [], at: '2026-12-24T08:00:00Z' },
    ],
  },
  '/api/v1/organization/branches': { items: [{ id: 'b1', version: 0, active: true, name: 'Kochi', legalEntityId: 'e1' }], total: 1 },
  '/api/v1/organization/departments': none,
  '/api/v1/organization/legal-entities': none,
  '/api/v1/organization/lists/designations': none,
  '/api/v1/organization/lists/grades': none,
  '/api/v1/organization/lists/employee_categories': none,
  '/api/v1/organization/lists/employment_types': none,
}

test('leave types: Loss of pay cannot be switched off, and a type in a policy keeps paid or unpaid', async () => {
  show(<LeaveTypeSetup />, base)
  expect(await screen.findByText('Loss of pay')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Switch off: Casual leave' })).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Switch off: Loss of pay' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Change: Casual leave' }))
  expect((screen.getByLabelText('This leave is paid') as HTMLInputElement).disabled).toBe(true)
})

test('a refused switch-off names the policies that still use the type', async () => {
  show(<><LeaveTypeSetup /><Toaster /></>, { ...base, 'PUT /api/v1/leave-types/cl/active': { status: 400, body: { code: 'leave-type.in-policy', items: ['Kochi staff', 'Everyone else'] } } })
  fireEvent.click(await screen.findByRole('button', { name: 'Switch off: Casual leave' }))
  expect(await screen.findByText('Take this type out of these policies first: Kochi staff, Everyone else.')).toBeDefined()
})

test('policies are listed in order with who they are for, the leave year and how many people fit none', async () => {
  show(<LeavePolicySetup />, base)
  expect(await screen.findByText('1. Kochi staff')).toBeDefined()
  expect(screen.getByText('2. Everyone else')).toBeDefined()
  expect(screen.getByText('SAMPLE')).toBeDefined()
  expect(await screen.findByText('For: Kochi')).toBeDefined()
  expect(screen.getByText('For: everyone in the legal company')).toBeDefined()
  expect(await screen.findByText('2 of 14 people fit no policy and only have Loss of pay.')).toBeDefined()
  expect(screen.getByText(/Leave year 01\/01\/2026 to 31\/12\/2026/)).toBeDefined()
  expect(screen.getByText('New joiners: Full month if they join by the 15th')).toBeDefined()
})

test('the order is changed by moving a policy and saving', async () => {
  const sent = show(<LeavePolicySetup />, base)
  fireEvent.click(await screen.findByRole('button', { name: 'Change order' }))
  fireEvent.click(screen.getByRole('button', { name: 'Move Everyone else up' }))
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/v1/leave-policies/order', body: { legalEntityId: 'e1', policyIds: ['p2', 'p1'] } }]))
})

test('a policy shows its rules, a change that counts later, and its history; a rule is changed with its version', async () => {
  const sent = show(<LeavePolicySetup />, base)
  fireEvent.click(await screen.findByRole('button', { name: 'Open: Kochi staff' }))
  expect(await screen.findByText('12 days a year, given every month')).toBeDefined()
  expect(screen.getByText('A saved change counts from 01/01/2027. See the history below.')).toBeDefined()
  expect(screen.getByText('Days: 12 → 8')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Add: Sick leave' })).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Change: Casual leave' }))
  const days = screen.getByLabelText('Days per year')
  fireEvent.change(days, { target: { value: '7.3' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  expect((await screen.findByRole('alert')).textContent).toContain('whole or half days')
  expect(sent).toEqual([])
  fireEvent.change(days, { target: { value: '10' } })
  fireEvent.change(screen.getByLabelText('The change counts from'), { target: { value: '2027-04-01' } })
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/v1/leave-policies/p1/rules/cl', body: { included: true, rule: { ...casual, days: 10 }, validFrom: '2027-04-01', version: 3 } }]))
})

test('the first policy starts from the ready-made set and the first day that is not locked', async () => {
  const sent = show(<LeavePolicySetup />, { ...base, '/api/v1/leave-settings': [{ ...settings, noPolicies: true, openFrom: '2026-04-01' }], '/api/v1/leave-policies': [], 'POST /api/v1/leave-policies': { status: 201, body: { id: 'p1' } } })
  fireEvent.click(await screen.findByRole('button', { name: 'Add policy' }))
  const form = within(screen.getByRole('dialog'))
  fireEvent.change(form.getByLabelText('Name *'), { target: { value: 'Office' } })
  expect((form.getByLabelText(/Ready-made set for the country/) as HTMLInputElement).checked).toBe(true)
  expect(form.queryByLabelText(/A copy of another policy/)).toBeNull()
  fireEvent.click(await form.findByLabelText('Kochi'))
  fireEvent.click(form.getByRole('button', { name: 'Save' }))
  await waitFor(() =>
    expect(sent).toEqual([{ method: 'POST', path: '/api/v1/leave-policies', body: { name: 'Office', legalEntityId: 'e1', start: 'TEMPLATE', people: { ...everyone, branchIds: ['b1'] }, validFrom: '2026-04-01' } }]),
  )
})

test('checking a person shows the policy and the days', async () => {
  show(<LeavePolicySetup />, {
    ...base,
    '/api/v1/employees': { items: [{ id: 'x1', name: 'Asha Nair', employeeNumber: 'E1' }], total: 1 },
    '/api/v1/leave-policies/check/x1': {
      policyName: 'Kochi staff', yearStart: '2026-01-01', yearEnd: '2026-12-31',
      lines: [
        { leaveType: 'Casual leave', credit: 'MONTHLY', days: 11.5, daysSoFar: 1, usableFrom: '2020-03-10', credits: [{ date: '2026-01-01', days: 1 }] },
        { leaveType: 'Maternity leave', credit: 'PER_CASE', days: 182, daysSoFar: 0, usableFrom: '2020-03-10', credits: [] },
      ],
    },
  })
  fireEvent.change(await screen.findByLabelText('Employee'), { target: { value: 'asha' } })
  await screen.findByRole('option', { name: 'Asha Nair (E1)' }, { timeout: 2000 })
  fireEvent.change(screen.getByLabelText('Choose'), { target: { value: 'x1' } })
  expect(await screen.findByText('11.5 days this leave year')).toBeDefined()
  expect(screen.getByText(/1 day given so far · can be used from 10\/03\/2020/)).toBeDefined()
  expect(screen.getByText('182 days for each case')).toBeDefined()
})
