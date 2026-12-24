import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { WaitingApprovals } from './WaitingApprovals'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const request = (n: number) => ({ id: `r${n}`, title: `Request ${n}`, typeLabel: 'General request', requesterName: 'Asha Nair', status: 'PENDING', createdAt: '2026-12-24T09:00:00Z' })

/** Renders the box with these requests waiting; `null` means the server fails. */
function show(inbox: { items: unknown[]; total: number } | null) {
  const asked: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: Request) => {
      const { pathname, search } = new URL(input.url)
      asked.push(pathname + search)
      if (pathname === '/api/v1/companies/mine') return Response.json({ activeId: 'c1', companies: [], permissions: [], modules: [] })
      if (pathname === '/api/v1/approvals/inbox') return inbox ? Response.json(inbox) : new Response(null, { status: 500 })
      return new Response(null, { status: 404 })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <WaitingApprovals />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

test('each waiting request is listed and opens in Approvals', async () => {
  show({ items: [request(1), request(2)], total: 2 })
  const link = await screen.findByRole('link', { name: /Request 1/ })
  expect(link.getAttribute('href')).toBe('/approvals/r1')
  expect(link.textContent).toContain('General request · Asha Nair · ')
  expect(screen.getByRole('heading').textContent).toBe('Waiting for your approval 2')
  expect(screen.queryByRole('link', { name: /See all/ })).toBeNull()
})

test('only five are asked for, with a link to the rest', async () => {
  const asked = show({ items: [1, 2, 3, 4, 5].map(request), total: 8 })
  expect((await screen.findByRole('link', { name: 'See all (8)' })).getAttribute('href')).toBe('/approvals')
  expect(asked).toContain('/api/v1/approvals/inbox?page=0&size=5')
})

test('there is no box while nothing waits', async () => {
  const asked = show({ items: [], total: 0 })
  await vi.waitFor(() => expect(asked).toContain('/api/v1/approvals/inbox?page=0&size=5'))
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(screen.queryByTestId('waiting-approvals')).toBeNull()
})

test('a failure is shown, not hidden as if nothing waits', async () => {
  show(null)
  expect(await screen.findByRole('alert')).toBeDefined()
})
