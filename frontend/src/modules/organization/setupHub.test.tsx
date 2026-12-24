import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { SetupHub } from './SetupHub'
import { SetupPage } from './SetupPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const EVERY = ['employees', 'attendance', 'leave', 'documents', 'policies', 'letters', 'self_service']

function show(permissions: string[], modules = EVERY, page = <SetupHub />, path = '/') {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({ activeId: 'c1', companies: [], permissions, modules })))
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[path]}>
        {page}
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

test('the Setup page groups every screen the person may open', async () => {
  show(['organization.view', 'roles.manage', 'workflow.manage'])
  expect((await screen.findByRole('link', { name: 'Branches' })).getAttribute('href')).toBe('/setup/branches')
  expect(screen.getByRole('heading', { name: 'Company' })).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Roles' })).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Approval chains' })).toBeTruthy()
})

test('screens and headings the person has no permission for are not shown', async () => {
  show(['organization.view'])
  await screen.findByRole('link', { name: 'Branches' })
  expect(screen.queryByRole('link', { name: 'Roles' })).toBeNull()
  expect(screen.queryByRole('link', { name: 'Letter templates' })).toBeNull()
  expect(screen.queryByRole('heading', { name: 'Access and approvals' })).toBeNull()
})

const SETUP = ['organization.view', 'attendance.setup', 'leave.setup', 'documents.types_manage', 'policies.manage', 'announcements.manage', 'letters.templates_manage']
const cards = () => screen.getAllByRole('link').map((a) => a.getAttribute('href')?.replace('/setup/', ''))

test('the cards of a module that is off are gone, and come back with it', async () => {
  show(SETUP, ['employees'])
  await screen.findByRole('link', { name: 'Branches' })
  for (const gone of ['shifts', 'holidays', 'punch-rules', 'attendance-rules', 'leave-types', 'leave-policies', 'document-types', 'policies', 'announcements', 'letter-templates', 'letter-signing']) {
    expect(cards()).not.toContain(gone)
  }
  expect(screen.queryByRole('heading', { name: 'Time and attendance' })).toBeNull()
  cleanup()
  show(SETUP)
  await screen.findByRole('link', { name: 'Branches' })
  for (const back of ['shifts', 'holidays', 'punch-rules', 'attendance-rules', 'leave-types', 'leave-policies', 'document-types', 'policies', 'announcements', 'letter-templates', 'letter-signing']) {
    expect(cards()).toContain(back)
  }
})

test('the sections come in a fixed order, each with its own screens', async () => {
  show([...SETUP, 'customfields.manage', 'notifications.manage', 'members.view', 'roles.manage', 'workflow.manage', 'audit.view'])
  await screen.findByRole('link', { name: 'Branches' })
  const sections = screen.getAllByRole('region').map((region) => [
    within(region).getByRole('heading').textContent,
    within(region).getAllByRole('link').map((a) => a.getAttribute('aria-label')),
  ])
  expect(sections).toEqual([
    ['Company', ['Profile and settings', 'Legal companies', 'Branches', 'Departments']],
    ['Employee records', ['Job titles', 'Grades', 'Categories', 'Employment types', 'Document types', 'Custom fields']],
    ['Time and attendance', ['Shifts', 'Attendance rules', 'Punching rules']],
    ['Leave and holidays', ['Leave types', 'Leave policies', 'Holidays']],
    ['Letters and communication', ['Letter templates', 'Letter signing', 'Policies', 'Announcements', 'Notification messages']],
    ['Access and approvals', ['Users and access', 'Roles', 'Approval chains', 'Audit log']],
  ])
})

test('holidays stay while leave is on, the rest of attendance does not', async () => {
  show(SETUP, ['employees', 'leave'])
  await screen.findByRole('link', { name: 'Branches' })
  expect(cards()).toContain('holidays')
  expect(cards()).toContain('leave-policies')
  expect(cards()).not.toContain('shifts')
})

test('the address of a setup screen that is off opens the Setup page', async () => {
  const page = (
    <Routes>
      <Route path="/setup/:section?" element={<SetupPage />} />
    </Routes>
  )
  show(SETUP, ['employees'], page, '/setup/letter-templates')
  expect(await screen.findByRole('heading', { name: 'Company setup' })).toBeTruthy()
  expect(await screen.findByRole('link', { name: 'Branches' })).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Back to Setup' })).toBeNull()
})
