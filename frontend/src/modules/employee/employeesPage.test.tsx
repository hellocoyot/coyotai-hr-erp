import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { EmployeesPage } from './EmployeesPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const people = [
  { id: 'e1', name: 'Asha Nair', employeeNumber: 'T-1', designation: 'Nurse', department: 'Ward', branch: 'Kochi', status: 'ACTIVE', signIn: 'NONE' },
  { id: 'e2', name: 'Ravi Kumar', employeeNumber: 'T-2', workEmail: 'ravi@example.test', signIn: 'INVITED' },
]
const named = (id: string, name: string) => ({ id, name })

function show(permissions: string[], found: () => unknown[] = () => people) {
  const asked: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      asked.push(url.pathname + url.search)
      const replies: Record<string, unknown> = {
        '/api/v1/companies/mine': { permissions, modules: ['attendance'] },
        '/api/v1/employees': { items: found(), total: found().length },
'/api/v1/organization/departments': { items: [named('d1', 'Ward')] },
        '/api/v1/organization/branches': { items: [named('b1', 'Kochi')] },
        '/api/v1/organization/legal-entities': { items: [] },
        '/api/v1/employees/sign-in/bulk-invite': { sent: 2, skipped: 0, failed: 0, moreMatched: false, rows: [] },
      }
      if (url.pathname.startsWith('/api/v1/organization/lists/')) return Response.json({ items: [] })
      return replies[url.pathname] === undefined ? new Response(null, { status: 404 }) : Response.json(replies[url.pathname])
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <EmployeesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

test('each line opens the person and says their job, branch, status and sign-in', async () => {
  show(['employee.view'])
  const line = await screen.findByRole('link', { name: /Asha Nair/ })
  expect(line.getAttribute('href')).toBe('/people/employees/e1')
  for (const text of ['T-1', 'Nurse', 'Ward', 'Kochi', 'Active', 'No sign-in yet']) expect(line.textContent).toContain(text)
  const second = screen.getByRole('link', { name: /Ravi Kumar/ })
  for (const text of ['ravi@example.test', 'No job yet', 'Invited']) expect(second.textContent).toContain(text)
  // Someone who may only look gets no boxes to tick and no buttons for them.
  expect(screen.queryByRole('checkbox')).toBeNull()
  expect(screen.queryByRole('button', { name: /Invite/ })).toBeNull()
  expect(screen.queryByRole('button', { name: 'Add employee' })).toBeNull()
})

test('ticking people brings up a bar with what can be done with them', async () => {
  show(['employee.view', 'members.manage', 'attendance.assign'])
  fireEvent.click(await screen.findByRole('checkbox', { name: 'Select Asha Nair' }))
  expect(screen.getByText('1 person chosen').parentElement?.className).not.toContain('hidden')
  fireEvent.click(screen.getByRole('checkbox', { name: 'Select this page' }))
  expect(screen.getByText('2 people chosen')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Give a shift (2)' })).toBeDefined()
  expect(screen.getByRole('button', { name: 'Invite selected (2)' })).toBeDefined()
  fireEvent.click(screen.getByRole('checkbox', { name: 'Select this page' }))
  expect(screen.getByText('0 people chosen').parentElement?.className).toContain('hidden')
})

test('the result of inviting everyone stays open when the invited people leave the filtered list', async () => {
  let left: unknown[] = people
  show(['employee.view', 'members.manage'], () => left)
  await screen.findByRole('link', { name: /Asha Nair/ })
  fireEvent.click(screen.getByRole('button', { name: 'Invite everyone shown (2)' }))
  left = []
  fireEvent.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Send invitations' }))
  await waitFor(() => expect(screen.queryByText('Asha Nair')).toBeNull())
  expect(screen.getByText('2 sent, 0 skipped, 0 not sent.')).toBeDefined()
})

test('a filter that finds nobody says so, and a phone sees how many filters are on', async () => {
  let found: unknown[] = people
  const asked = show(['employee.view'], () => found)
  await screen.findByRole('link', { name: /Asha Nair/ })
  expect(await screen.findByRole('button', { name: 'Filters' })).toBeDefined()
  found = []
  fireEvent.change(screen.getByLabelText('Department'), { target: { value: 'd1' } })
  expect(await screen.findByText('No employee matches your search.')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Filters (1)' })).toBeDefined()
  expect(asked.some((path) => path.includes('department=d1'))).toBe(true)
})
