import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { BulkInvite } from './BulkInvite'
import { SignInTab } from './SignInTab'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const view = (over: Record<string, unknown> = {}) => ({
  state: 'NONE',
  canManage: true,
  canRoles: true,
  inviteEmail: 'asha@example.test',
  roles: [],
  ...over,
})

type Call = { method: string; path: string; body?: unknown }

/** Answers by "METHOD /path"; remembers every call so a test can look at what was sent. */
function serve(replies: Record<string, unknown>) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      const text = request.method === 'GET' ? '' : await request.clone().text()
      calls.push({ method: request.method, path, body: text ? JSON.parse(text) : undefined })
      const reply = replies[`${request.method} ${path}`]
      if (reply === undefined) return new Response(null, { status: 404 })
      return reply === null ? new Response(null, { status: 204 }) : Response.json(reply)
    }),
  )
  return calls
}

function wrap(node: React.ReactNode) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{node}</MemoryRouter>
    </QueryClientProvider>,
  )
}

const GET = 'GET /api/v1/employees/e1/sign-in'

test('a person with no sign-in and an email can be invited', async () => {
  const calls = serve({ [GET]: view(), 'POST /api/v1/employees/e1/sign-in/invite': { result: 'SENT', accountEmail: 'asha@example.test' } })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  expect(await screen.findByText('An invitation will go to asha@example.test.')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Invite to sign in' }))
  await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.path.endsWith('/invite'))).toBe(true))
  expect(calls.find((c) => c.path.endsWith('/invite'))?.body).toEqual({ confirmLink: false })
})

test('without any email the invitation button is not offered', async () => {
  serve({ [GET]: view({ inviteEmail: undefined }) })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  expect(await screen.findByText(/There is no email address/)).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Invite to sign in' })).toBeNull()
})

test('an existing account is linked only after the person confirms', async () => {
  const calls = serve({
    [GET]: view({ existingAccountEmail: 'asha@example.test' }),
    'POST /api/v1/employees/e1/sign-in/invite': { result: 'LINKED', accountEmail: 'asha@example.test' },
  })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  fireEvent.click(await screen.findByRole('button', { name: 'Link this sign-in' }))
  // Nothing has been sent yet: the question comes first.
  const dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/Check that the email belongs to this person/)).toBeTruthy()
  expect(calls.some((c) => c.method === 'POST')).toBe(false)
  fireEvent.click(within(dialog).getByRole('button', { name: 'Yes, link it' }))
  await waitFor(() => expect(calls.find((c) => c.path.endsWith('/invite'))?.body).toEqual({ confirmLink: true }))
})

test('someone invited but without a password can be sent the invitation again', async () => {
  const calls = serve({
    [GET]: view({ state: 'INVITED', accountEmail: 'asha@example.test', membershipId: 'm1' }),
    'GET /api/v1/access/roles': { items: [] },
    'POST /api/v1/employees/e1/sign-in/resend': null,
  })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  fireEvent.click(await screen.findByRole('button', { name: 'Send the invitation again' }))
  await waitFor(() => expect(calls.some((c) => c.path.endsWith('/resend'))).toBe(true))
})

test('a person who can sign in shows their roles and can lose access only after confirming', async () => {
  const calls = serve({
    [GET]: view({ state: 'ACTIVE', accountEmail: 'asha@example.test', membershipId: 'm1', roles: [{ builtin: 'HR_EXECUTIVE', scopeType: 'COMPANY', scopeIds: [] }] }),
    'GET /api/v1/access/roles': { items: [] },
    'POST /api/v1/employees/e1/sign-in/remove': null,
  })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  expect(await screen.findByText('HR executive')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Remove access' }))
  const dialog = await screen.findByRole('alertdialog')
  expect(calls.some((c) => c.path.endsWith('/remove'))).toBe(false)
  fireEvent.click(within(dialog).getByRole('button', { name: 'Remove access' }))
  await waitFor(() => expect(calls.some((c) => c.path.endsWith('/remove'))).toBe(true))
})

test('someone who may only look sees no buttons', async () => {
  serve({ [GET]: view({ canManage: false, canRoles: false }) })
  wrap(<SignInTab employeeId="e1" name="Asha Nair" />)
  await screen.findByText(/cannot sign in yet/)
  expect(screen.queryByRole('button')).toBeNull()
})

test('the bulk invitation asks first, then lists what happened to each person', async () => {
  const calls = serve({
    'POST /api/v1/employees/sign-in/bulk-invite': {
      sent: 1,
      skipped: 2,
      failed: 0,
      moreMatched: false,
      rows: [
        { employeeId: 'a', employeeNumber: 'E-1', name: 'Asha Nair', result: 'SENT' },
        { employeeId: 'b', employeeNumber: 'E-2', name: 'Ravi Kumar', result: 'SKIPPED', reason: 'no-email' },
        { employeeId: 'c', employeeNumber: 'E-3', name: 'Mina Shah', result: 'SKIPPED', reason: 'email-has-account' },
      ],
    },
  })
  const cleared = vi.fn()
  wrap(<BulkInvite selected={['a', 'b', 'c']} filters={{ signIn: 'NONE' }} total={3} clearSelection={cleared} />)
  fireEvent.click(screen.getByRole('button', { name: 'Invite selected (3)' }))
  const dialog = await screen.findByRole('alertdialog')
  expect(calls.length).toBe(0)
  fireEvent.click(within(dialog).getByRole('button', { name: 'Send invitations' }))
  expect(await screen.findByText('1 sent, 2 skipped, 0 not sent.')).toBeTruthy()
  expect(screen.getByText(/No email address/)).toBeTruthy()
  expect(screen.getByText(/open the person to link it/)).toBeTruthy()
  expect(calls[0].body).toEqual({ ids: ['a', 'b', 'c'] })
  expect(cleared).toHaveBeenCalled()
})

test('inviting everyone shown sends the list filters, and nothing is chosen when nobody is ticked', async () => {
  const calls = serve({ 'POST /api/v1/employees/sign-in/bulk-invite': { sent: 0, skipped: 0, failed: 0, moreMatched: true, rows: [] } })
  wrap(<BulkInvite selected={[]} filters={{ signIn: 'NONE', branch: 'b1' }} total={450} clearSelection={() => {}} />)
  expect((screen.getByRole('button', { name: 'Invite selected (0)' }) as HTMLButtonElement).disabled).toBe(true)
  fireEvent.click(screen.getByRole('button', { name: 'Invite everyone shown (450)' }))
  const dialog = await screen.findByRole('alertdialog')
  expect(within(dialog).getByText(/at most 200 at a time/)).toBeTruthy()
  fireEvent.click(within(dialog).getByRole('button', { name: 'Send invitations' }))
  expect(await screen.findByText(/Only the first 200 were handled/)).toBeTruthy()
  expect(calls[0].body).toEqual({ signIn: 'NONE', branch: 'b1' })
})
