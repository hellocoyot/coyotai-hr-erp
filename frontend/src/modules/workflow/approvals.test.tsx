import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { ApprovalsPage } from './ApprovalsPage'
import { MyRequestsPage } from './MyRequestsPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const request = (over: Record<string, unknown> = {}) => ({
  id: 'r1', type: 'general.request', typeLabel: 'General request', title: 'New chair', summary: 'The old one broke.',
  requesterId: 'u1', requesterName: 'Asha Nair', status: 'PENDING', createdAt: '2026-12-24T09:00:00Z', canDecide: true, ...over,
})
const step = (over: Record<string, unknown> = {}) => ({ position: 1, kind: 'COMPANY_ADMINS', status: 'PENDING', anyAdmin: true, escalated: false, ...over })
const detail = (over: Record<string, unknown> = {}, steps = [step()]) => ({ request: request(over), payload: {}, steps, events: [], canCancel: false, canSendBack: true, canResubmit: false, canEditHere: false, choices: [] as string[] })

function show(address: string, replies: Record<string, unknown>) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (asked: Request) => {
      const reply = replies[`${asked.method} ${new URL(asked.url).pathname}`]
      if (reply instanceof Response) return reply
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[address]}>
        <Routes>
          <Route path="/approvals/:id?" element={<ApprovalsPage />} />
          <Route path="/me/requests/:id?" element={<MyRequestsPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

test('the inbox shows who asked, and a request opens with its title, words and steps', async () => {
  show('/approvals', { 'GET /api/v1/approvals/inbox': { total: 1, items: [request()] }, 'GET /api/v1/approvals/r1': detail() })
  const row = await screen.findByRole('button', { name: /New chair/ })
  expect(row.textContent).toContain('Asha Nair · General request')
  expect(screen.queryByText(/stand-in/i)).toBeNull()
  fireEvent.click(row)
  const panel = within(await screen.findByRole('dialog'))
  expect(await panel.findByRole('heading', { name: 'New chair' })).toBeDefined()
  expect(panel.getByText('The old one broke.')).toBeDefined()
  expect(within(panel.getByRole('region', { name: 'Steps' })).getByText('Any Company admin')).toBeDefined()
})

test('when a decision is refused, the reason stands beside the buttons', async () => {
  show('/approvals/r1', {
    'GET /api/v1/approvals/inbox': { total: 0, items: [] },
    'GET /api/v1/approvals/r1': detail(),
    'POST /api/v1/approvals/r1/reject': Response.json({ code: 'nothing.known' }, { status: 409 }),
  })
  const decision = await screen.findByRole('region', { name: 'Your decision' })
  fireEvent.click(within(decision).getByRole('button', { name: 'Reject' }))
  expect(await within(decision).findByRole('alert')).toBeDefined()
})

test('an excuse is approved only after picking one of the two choices, and the decision is shown afterwards', async () => {
  const sent: unknown[] = []
  const excuse = { type: 'attendance.correction', typeLabel: 'Attendance correction', title: 'Attendance request' }
  const asked = { ...detail(excuse), choices: ['MARK_ONLY', 'WITH_CREDIT'] }
  show('/approvals/r1', { 'GET /api/v1/approvals/inbox': { total: 0, items: [] }, 'GET /api/v1/approvals/r1': asked, 'POST /api/v1/approvals/r1/approve': new Response(null, { status: 204 }) })
  const answer = globalThis.fetch
  vi.stubGlobal('fetch', async (request: Request) => {
    if (request.method === 'POST') sent.push(await request.clone().json())
    return answer(request)
  })
  const decision = within(await screen.findByRole('region', { name: 'Your decision' }))
  fireEvent.click(decision.getByRole('button', { name: 'Approve' }))
  expect((await decision.findByRole('alert')).textContent).toBe('Choose one of the two before you approve.')
  expect(sent).toEqual([])
  fireEvent.click(decision.getByRole('radio', { name: /give credit for the missed time/ }))
  expect(decision.queryByRole('alert')).toBeNull()
  fireEvent.click(decision.getByRole('button', { name: 'Approve' }))
  await waitFor(() => expect(sent).toEqual([{ note: '', choice: 'WITH_CREDIT' }]))
  cleanup()
  show('/approvals/r1', { 'GET /api/v1/approvals/inbox': { total: 0, items: [] }, 'GET /api/v1/approvals/r1': { ...detail({ ...excuse, status: 'APPROVED', canDecide: false }), choice: 'MARK_ONLY' } })
  expect(await screen.findByText('Remove the mark only')).toBeDefined()
  expect(screen.queryByRole('radio')).toBeNull()
})

test.each(['SENT_BACK', 'CANCELLED'])('a step that sent the request back does not read as rejected (%s)', async (status) => {
  show('/approvals/r1', {
    'GET /api/v1/approvals/inbox': { total: 0, items: [] },
    'GET /api/v1/approvals/r1': detail({ status, canDecide: false }, [step({ status: 'REJECTED' })]),
  })
  const steps = within(await screen.findByRole('region', { name: 'Steps' }))
  expect(steps.getByText('Sent back')).toBeDefined()
  expect(steps.queryByText('Rejected')).toBeNull()
})

test('my requests are one list that says how each one stands, and a tap opens one', async () => {
  show('/me/requests', {
    'GET /api/v1/approvals/mine': {
      total: 2,
      items: [request({ status: 'SENT_BACK', canDecide: false }), request({ id: 'r2', title: 'Second request', waitingOn: step(), canDecide: false })],
    },
    'GET /api/v1/approvals/r1': detail({ status: 'SENT_BACK', canDecide: false }),
  })
  const list = await screen.findByRole('list', { name: 'Requests you sent' })
  const [first, second] = within(list).getAllByRole('button')
  expect(first.textContent).toContain('Sent back')
  expect(second.textContent).toContain('Waiting for Any Company admin')
  fireEvent.click(first)
  const panel = within(await screen.findByRole('dialog', { name: 'Request' }))
  expect((await panel.findByRole('region', { name: 'Steps' })).textContent).toContain('You sent it')
})

test('an attendance request that was sent back says where to change it', async () => {
  show('/me/requests/r1', {
    'GET /api/v1/approvals/mine': { total: 1, items: [request({ type: 'attendance.correction', status: 'SENT_BACK', canDecide: false })] },
    'GET /api/v1/approvals/r1': detail({ type: 'attendance.correction', status: 'SENT_BACK', canDecide: false }),
  })
  expect((await screen.findByRole('link', { name: 'Open My attendance' })).getAttribute('href')).toBe('/me/attendance')
})
