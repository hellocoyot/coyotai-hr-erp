import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { CHANGE_FIELDS } from './changeValues'
import { MyProfilePage } from './MyProfilePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const named = (name: string) => ({ id: name, name })
const job = {
  canEdit: false,
  dateOfJoining: '2022-04-01',
  current: {
    validFrom: '2022-04-01', designation: named('Nurse'), department: named('Ward'), branch: named('Kochi'), legalEntity: named('Sample Pvt Ltd'),
    employmentType: named('Permanent'), employmentStatus: 'ACTIVE',
  },
}

function show(address = '/me/profile', openRequestId?: string) {
  const asked: string[] = []
  const replies: Record<string, unknown> = {
    '/api/v1/employees/me': { id: 'e1', name: 'Asha Nair', employeeNumber: 'T-1', gender: 'FEMALE', contactNumber: '+91 90000 00000', customValues: {} },
    '/api/v1/employees/e1/job': job,
    '/api/v1/employees/e1/identifiers': [],
    '/api/v1/employees/e1/bank-accounts': [],
    '/api/v1/me/change-options': { openRequestId, fields: CHANGE_FIELDS.map((field) => ({ field, value: '' })) },
  }
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      asked.push(path)
      return replies[path] === undefined ? new Response(null, { status: 404 }) : Response.json(replies[path])
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[address]}>
        <MyProfilePage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

test('the profile opens on personal details, with the job beside the name and the rest behind tabs', async () => {
  const asked = show()
  expect(await screen.findByText('Nurse · Ward')).toBeDefined()
  expect(screen.getByText('T-1 · Kochi')).toBeDefined()
  expect(screen.getByText('+91 90000 00000')).toBeDefined()
  // ID numbers and bank accounts are not even fetched until their tab is opened.
  expect(asked.some((path) => /identifiers|bank-accounts/.test(path))).toBe(false)
  fireEvent.click(screen.getByRole('tab', { name: 'ID and bank' }))
  expect(await screen.findByRole('heading', { name: 'Bank accounts' })).toBeDefined()
  expect(screen.queryByText('+91 90000 00000')).toBeNull()
})

test('the address can open a tab', async () => {
  show('/me/profile?tab=job')
  expect(await screen.findByRole('heading', { name: 'Job details' })).toBeDefined()
  expect(screen.getByRole('tab', { name: 'Job and pay' }).getAttribute('aria-selected')).toBe('true')
})

test('the form for asking a change holds every field that may be changed, by subject', async () => {
  show()
  const ask = await screen.findByRole('button', { name: 'Ask HR to change my details' })
  await vi.waitFor(() => expect((ask as HTMLButtonElement).disabled).toBe(false))
  fireEvent.click(ask)
  const form = within(await screen.findByRole('dialog'))
  expect(form.getAllByRole('group').map((g) => g.querySelector('legend')?.textContent)).toEqual(['Contact', 'Addresses', 'Emergency contact', 'Basic details'])
  expect(form.getAllByRole('textbox').length + form.getAllByRole('combobox').length).toBe(CHANGE_FIELDS.length)
})

test('while a change waits for HR, another cannot be asked and the waiting one is linked', async () => {
  show('/me/profile', 'r9')
  const note = await screen.findByTestId('change-waiting')
  expect(within(note).getByRole('link').getAttribute('href')).toBe('/me/requests/r9')
  expect((screen.getByRole('button', { name: 'Ask HR to change my details' }) as HTMLButtonElement).disabled).toBe(true)
})

test('a wrong value is not sent, and the form goes to the field that has to be put right', async () => {
  const asked = show()
  const ask = await screen.findByRole('button', { name: 'Ask HR to change my details' })
  await vi.waitFor(() => expect((ask as HTMLButtonElement).disabled).toBe(false))
  fireEvent.click(ask)
  const form = within(await screen.findByRole('dialog'))
  fireEvent.change(form.getByLabelText('Personal email'), { target: { value: 'not an email' } })
  fireEvent.click(form.getByRole('button', { name: 'Send to HR' }))
  await vi.waitFor(() => expect(document.activeElement).toBe(form.getByLabelText('Personal email')))
  expect(asked).not.toContain('/api/v1/me/changes')
})
