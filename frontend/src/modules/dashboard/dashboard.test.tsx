import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { DashboardPage } from './DashboardPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const person = (n: number, over: Record<string, unknown> = {}) => ({ employeeId: `e${n}`, name: `Person ${n}`, employeeNumber: `TST-${n}`, ...over })
const list = (items: unknown[], count = items.length) => ({ count, items })

const dashboard = (over: Record<string, unknown> = {}) => ({
  today: '2026-12-19',
  total: 12,
  active: 10,
  newJoinings: list([person(1, { date: '2026-12-10' })]),
  onProbation: list([]),
  birthdays: list([person(2, { date: '2027-01-05' })]),
  anniversaries: list([person(3, { date: '2026-12-25', number: 3 })]),
  renewals: list([]),
  onNotice: list([person(4, { number: 30 })]),
  pendingDocuments: 4,
  pendingApprovals: 2,
  byDepartment: [{ id: 'd1', name: 'Care', count: 8 }, { id: 'd2', name: 'Admin', count: 4 }],
  byBranch: [{ id: 'b1', name: 'Kochi', count: 12 }],
  ...over,
})

function show(replies: Record<string, unknown>) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const reply = replies[new URL(request.url).pathname]
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

test('the numbers and lists are shown, birthdays by day and month only', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  expect((await screen.findByTestId('card-total')).textContent).toContain('12')
  expect(screen.getByTestId('card-active').textContent).toContain('10')
  expect(screen.getByTestId('card-birthdays').textContent).toContain('05/01')
  expect(screen.getByTestId('card-birthdays').textContent).not.toContain('2027')
  expect(screen.getByTestId('card-anniversaries').textContent).toContain('3 years')
  expect(screen.getByTestId('card-onNotice').textContent).toContain('30 days of notice')
  expect(screen.getByTestId('card-onProbation').textContent).toContain('Nobody.')
  expect(screen.getByRole('link', { name: 'Person 2' }).getAttribute('href')).toBe('/people/employees/e2')
})

test('pending approvals link to the inbox and pending documents to the report; no documents card without the permission', async () => {
  show({ '/api/v1/dashboard/hr': dashboard(), '/api/v1/companies/mine': { companies: [], permissions: [], modules: ['reports'] } })
  expect(within(await screen.findByTestId('card-pendingApprovals')).getByRole('link').getAttribute('href')).toBe('/approvals')
  expect((await within(screen.getByTestId('card-pendingDocuments')).findByRole('link')).getAttribute('href')).toBe('/reports/pending-documents')
  cleanup()
  // Without the Reports module the number stays, with nowhere to go.
  show({ '/api/v1/dashboard/hr': dashboard(), '/api/v1/companies/mine': { companies: [], permissions: [], modules: [] } })
  await screen.findByTestId('card-pendingDocuments')
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(within(screen.getByTestId('card-pendingDocuments')).queryByRole('link')).toBeNull()
  cleanup()
  show({ '/api/v1/dashboard/hr': dashboard({ pendingDocuments: null }) })
  await screen.findByTestId('card-total')
  expect(screen.queryByTestId('card-pendingDocuments')).toBeNull()
})

test('the lists stand in named sections: follow-up first, then new people, then where people work', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  await screen.findByTestId('card-total')
  expect(screen.getAllByRole('region').map((r) => within(r).getByRole('heading', { level: 2 }).textContent)).toEqual(['Needs follow-up', 'New people and celebrations', 'Where people work'])
  const boxes = (name: string) => within(screen.getByRole('region', { name })).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)
  expect(boxes('Needs follow-up')).toEqual(['On probation', 'Contract renewals', 'Under notice period'])
  expect(boxes('New people and celebrations')).toEqual(['New joinings', 'Birthdays', 'Work anniversaries'])
  expect(screen.getByTestId('card-renewals').textContent).toContain('Next 60 days')
})

test('strength is shown as bars with the counts', async () => {
  show({ '/api/v1/dashboard/hr': dashboard() })
  expect(await screen.findByText('Employees by department')).toBeDefined()
  expect(screen.getByText('Care')).toBeDefined()
  expect(screen.getByText('Kochi')).toBeDefined()
})

test('a long list shows the first few names and the rest in a side panel', async () => {
  const many = Array.from({ length: 8 }, (_, i) => person(i + 10, { date: '2026-12-12' }))
  show({ '/api/v1/dashboard/hr': dashboard({ newJoinings: list(many) }) })
  const card = await screen.findByTestId('card-newJoinings')
  expect(within(card).getAllByRole('listitem')).toHaveLength(5)
  fireEvent.click(within(card).getByRole('button', { name: 'Show all (8)' }))
  expect(await screen.findByText('Person 17')).toBeDefined()
})
