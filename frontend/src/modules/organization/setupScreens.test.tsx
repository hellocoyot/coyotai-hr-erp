import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { AuditPage } from '../audit/AuditPage'
import { WordingPage } from '../notification/WordingPage'
import { ChainsPage } from '../workflow/ChainsPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Sent = { method: string; path: string; body: unknown }

/** Renders a page with the server's answers replaced and remembers what it saved. */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  const sent: Sent[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      if (request.method !== 'GET') {
        sent.push({ method: request.method, path, body: await request.clone().json().catch(() => undefined) })
        return new Response(null, { status: 204 })
      }
      return replies[path] === undefined ? new Response(null, { status: 404 }) : Response.json(replies[path])
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return sent
}

test('approval chains are one list with who decides, and one opens to be changed', async () => {
  const sent = show(<ChainsPage />, {
    '/api/v1/approvals/chains': [
      { type: 'general.request', label: 'General request', customised: false, conditionFields: [], steps: [{ kind: 'REPORTING_MANAGER' }], kinds: [], groups: [] },
      { type: 'leave.request', label: 'Leave', customised: true, conditionFields: ['days'], steps: [{ kind: 'REPORTING_MANAGER' }, { kind: 'ROLE', builtin: 'HR_MANAGER', conditionField: 'days', conditionOp: 'GT', conditionValue: '3' }], kinds: [], groups: [] },
    ],
    '/api/v1/approvals/chains/roles': [{ builtin: 'HR_MANAGER', name: 'HR manager' }],
    '/api/v1/approvals/chains/places': { branches: [], departments: [] },
    '/api/v1/approvals/people': [],
  })
  const leave = (await screen.findByRole('heading', { name: 'Leave' })).closest('li')!
  expect(within(leave).getByText('Using your own chain.')).toBeDefined()
  expect(within(leave).getByText(/^HR manager/).textContent).toBe('HR manager (only for some requests)')
  // Nothing is open to be changed by accident.
  expect(screen.queryByLabelText('Who decides')).toBeNull()

  fireEvent.click(screen.getByRole('button', { name: 'Change: General request' }))
  const form = within(screen.getByRole('dialog', { name: 'General request' }))
  fireEvent.change(form.getByLabelText('Who decides'), { target: { value: 'COMPANY_ADMINS' } })
  fireEvent.click(form.getByRole('button', { name: 'Save' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/v1/approvals/chains/general.request', body: { steps: [{ kind: 'COMPANY_ADMINS' }] } }]))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
})

test('different steps for a department or a kind of leave are added, put in order and taken away', async () => {
  const group = (id: string, departmentIds: string[], kindIds: string[]) => ({ id, branchIds: [], departmentIds, kindIds, steps: [{ kind: 'DEPARTMENT_HEAD' }] })
  const sent = show(<ChainsPage />, {
    '/api/v1/approvals/chains': [
      {
        type: 'leave.request', label: 'Leave', customised: false, conditionFields: [], steps: [{ kind: 'REPORTING_MANAGER' }],
        kinds: [{ id: 'k1', name: 'Sick leave', active: true }, { id: 'k2', name: 'Old leave', active: false }],
        groups: [group('g1', ['d1'], []), group('g2', [], ['k1'])],
      },
    ],
    '/api/v1/approvals/chains/roles': [],
    '/api/v1/approvals/chains/places': { branches: [{ id: 'b1', name: 'Kochi', active: true }], departments: [{ id: 'd1', name: 'Nursing', active: true }] },
    '/api/v1/approvals/people': [],
  })
  expect(await screen.findByText('For Nursing')).toBeDefined()
  expect(screen.getByText('For Sick leave')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Use earlier: Sick leave' }))
  await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/v1/approvals/chains/leave.request/group-order', body: { ids: ['g2', 'g1'] } }]))

  fireEvent.click(screen.getByRole('button', { name: 'Add different steps: Leave' }))
  let form = within(screen.getByRole('dialog', { name: 'Different steps: Leave' }))
  expect(form.queryByLabelText('Old leave')).toBeNull()
  fireEvent.click(form.getByLabelText('Kochi'))
  fireEvent.click(form.getByLabelText('Sick leave'))
  fireEvent.click(form.getByRole('button', { name: 'Save' }))
  await waitFor(() =>
    expect(sent[1]).toEqual({
      method: 'POST',
      path: '/api/v1/approvals/chains/leave.request/groups',
      body: { branchIds: ['b1'], departmentIds: [], kindIds: ['k1'], steps: [{ kind: 'REPORTING_MANAGER' }] },
    }),
  )
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())

  fireEvent.click(screen.getByRole('button', { name: 'Change: Leave, Nursing' }))
  form = within(screen.getByRole('dialog', { name: 'Different steps: Leave' }))
  expect((form.getByLabelText('Nursing') as HTMLInputElement).checked).toBe(true)
  fireEvent.click(form.getByRole('button', { name: 'Remove these steps' }))
  await waitFor(() => expect(sent[2]).toMatchObject({ method: 'DELETE', path: '/api/v1/approvals/chains/leave.request/groups/g1' }))
})

test('notification messages are one list, and the original wording is offered only where it was changed', async () => {
  const sent = show(<WordingPage />, {
    '/api/v1/notifications/wording': [
      { type: 'a', label: 'My request was decided', subject: 'Decided: {title}', body: 'See {title}.', placeholders: ['title'], customised: false },
      { type: 'b', label: 'I have not punched in', subject: 'Punch in!', body: 'Now.', placeholders: [], customised: true },
    ],
  })
  expect(await screen.findByText('Decided: {title}')).toBeDefined()
  expect(screen.getAllByText('Your wording')).toHaveLength(1)
  fireEvent.click(screen.getByRole('button', { name: 'Change: My request was decided' }))
  expect(screen.getByText('You can use: {title}')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Use the original wording' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  fireEvent.click(screen.getByRole('button', { name: 'Change: I have not punched in' }))
  fireEvent.click(screen.getByRole('button', { name: 'Use the original wording' }))
  await waitFor(() => expect(sent.map((s) => `${s.method} ${s.path}`)).toEqual(['DELETE /api/v1/notifications/wording/b']))
})

test('the audit log shows what a change altered at once, and the values of a new record on a tap', async () => {
  const entry = { at: '2026-12-24T08:00:00Z', actor: 'hr@example.test', entityType: 'Branch' }
  show(<AuditPage />, {
    '/api/v1/audit/entity-types': ['Branch'],
    '/api/v1/audit': {
      total: 2,
      items: [
        { ...entry, id: '1', action: 'UPDATE', summary: 'Branch “Kochi”', changes: { radiusM: { from: 100, to: 250 } } },
        { ...entry, id: '2', action: 'CREATE', summary: 'Branch “Pune”', changes: { timeZone: { to: 'Asia/Kolkata' } } },
      ],
    },
  })
  expect((await screen.findByText('250')).closest('details')).toBeNull()
  const details = screen.getByText('Asia/Kolkata').closest('details')!
  expect(details.open).toBe(false)
  expect(within(details).getByText('Show the details')).toBeDefined()
})
