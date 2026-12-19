import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { SetupHub } from './SetupHub'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function show(permissions: string[]) {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json({ activeId: 'c1', companies: [], permissions })))
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <SetupHub />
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
  expect(screen.queryByRole('heading', { name: 'People and access' })).toBeNull()
})
