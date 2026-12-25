import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { CompaniesPage } from './CompaniesPage'
import { JobsPage } from './JobsPage'
import { LogPage } from './LogPage'
import { PlansPage } from './PlansPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const company = (n: number) => ({ id: `c${n}`, name: `Company ${n}`, status: 'ACTIVE', planId: 'p1', people: n, createdAt: '2026-12-01T10:00:00Z', version: 0 })
const plan = { id: 'p1', name: 'Pilot', active: true, modules: ['employees', 'leave'], version: 0 }

/** Shows a page to a platform admin (or a support person) with the given answers; returns the addresses asked for. */
function show(page: ReactNode, answers: Record<string, unknown>, admin = true) {
  const asked: URL[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      asked.push(url)
      const all: Record<string, unknown> = {
        '/api/v1/auth/me': { email: 'a@example.test', fullName: 'Asha Nair', platformAdmin: admin, platformSupport: !admin },
        '/api/platform/v1/plans': [plan],
        '/api/platform/v1/modules': ['employees', 'leave', 'payroll'],
        ...answers,
      }
      return url.pathname in all ? Response.json(all[url.pathname]) : new Response(null, { status: 404 })
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

test('companies past the first page can be reached, and a search starts at the first page again', async () => {
  const asked = show(<CompaniesPage />, { '/api/platform/v1/companies': { items: [company(1), company(2)], total: 60 } })
  const last = () => asked.filter((url) => url.pathname.endsWith('/companies')).at(-1)!.searchParams
  expect(await screen.findByText('Page 1 of 3')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Next' }))
  expect(await screen.findByText('Page 2 of 3')).toBeTruthy()
  await waitFor(() => expect(last().get('page')).toBe('1'))
  fireEvent.change(screen.getByRole('searchbox', { name: 'Search companies' }), { target: { value: 'x' } })
  await waitFor(() => expect(last().get('search')).toBe('x'))
  expect(last().get('page')).toBe('0')
})

test('a support person sees the companies but no button to add one', async () => {
  show(<CompaniesPage />, { '/api/platform/v1/companies': { items: [company(1)], total: 1 } }, false)
  const link = await screen.findByRole('link', { name: /Company 1/ })
  expect(link.getAttribute('href')).toBe('/platform/companies/c1')
  expect(screen.queryByRole('button', { name: 'New company' })).toBeNull()
})

test('a plan names the modules it includes, and only those', async () => {
  show(<PlansPage />, {})
  const list = await screen.findByRole('list', { name: 'Plans' })
  expect(await within(list).findByText('Leave')).toBeTruthy()
  expect(within(list).queryByText('Payroll')).toBeNull()
})

test('jobs have plain names; one without a name yet is shown by its code', async () => {
  const run = (status: string) => ({ status, startedAt: '2026-12-25T02:30:00Z', message: 'Done' })
  show(<JobsPage />, {
    '/api/platform/v1/jobs': [
      { name: 'workflow.reminders', description: 'Reminds', cron: '0 20 * * * *', lastRun: run('OK') },
      { name: 'new.job', description: 'New', cron: '0 30 2 * * *', lastRun: run('FAILED') },
      { name: 'documents.expiry', description: 'Expiry', cron: '0 */15 * * * *' },
    ],
  })
  const row = async (name: string) => (await screen.findByRole('heading', { name })).closest('li')!
  expect((await row('Approval reminders')).textContent).toContain('Every hour, 20 minutes past the hour')
  expect((await row('new.job')).textContent).toContain('Failed')
  expect((await row('Document expiry reminders')).textContent).toContain('Has not run yet')
})

test('the log puts entries under their day and names a job the way the jobs page does', async () => {
  show(<LogPage />, {
    '/api/platform/v1/log': {
      total: 3,
      items: [
        { at: '2026-12-25T12:00:00', action: 'job.run', detail: 'workflow.reminders: OK', actor: 'a@example.test' },
        { at: '2026-12-25T11:00:00', action: 'company.suspended', company: 'Company 1', actor: 'a@example.test' },
        { at: '2026-12-24T12:00:00', action: 'plan.created', detail: 'Pilot', actor: 'a@example.test' },
      ],
    },
  })
  const today = await screen.findByRole('region', { name: /December 25, 2026/ })
  expect(within(today).getAllByRole('listitem')).toHaveLength(2)
  expect(within(today).getByText('Approval reminders: Worked')).toBeTruthy()
  expect(within(screen.getByRole('region', { name: /December 24, 2026/ })).getByText('Plan created')).toBeTruthy()
})
