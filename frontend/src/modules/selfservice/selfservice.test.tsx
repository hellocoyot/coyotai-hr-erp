import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { AnnouncementsPage } from './AnnouncementsPage'
import { MyDocumentsPage } from './MyDocumentsPage'
import { MyLettersPage } from './MyLettersPage'
import { HomePage } from '../system/HomePage'
import { MySummary } from './MySummary'
import { PoliciesPage } from './PoliciesPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const EVERYTHING_ON = { activeId: 'c1', companies: [], permissions: [], modules: ['self_service', 'documents', 'letters', 'policies'] }

/** Renders a page with the server's answers replaced; anything not listed is "not found". */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const reply = { '/api/v1/companies/mine': EVERYTHING_ON, ...replies }[new URL(request.url).pathname]
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
}

const document = (over: Record<string, unknown>) => ({
  id: 'd1', version: 0, typeId: 't1', typeName: 'Address proof', confidential: false, typeHasExpiry: false, title: 'Rent', fileName: 'rent.pdf',
  uploadedAt: '2026-12-01T10:00:00Z', status: 'PENDING', active: true, olderFiles: [], ...over,
})

test('policies are listed with a download link', async () => {
  show(<PoliciesPage />, { '/api/v1/policies/mine': [{ id: 'p1', title: 'Code of conduct', note: 'Read it once a year', fileName: 'c.pdf', fileUploadedAt: '2026-12-01T10:00:00Z' }] })
  const link = await screen.findByRole('link', { name: 'Download Code of conduct' })
  expect(link.getAttribute('href')).toBe('/api/v1/policies/p1/file')
  expect(screen.getByText('Read it once a year')).toBeDefined()
})

test('a person with no policies is told so', async () => {
  show(<PoliciesPage />, { '/api/v1/policies/mine': [] })
  expect(await screen.findByText('There are no policies for you yet.')).toBeDefined()
})

test('letters download from my own address, not the HR list', async () => {
  show(<MyLettersPage />, { '/api/v1/me/letters': { total: 1, items: [{ id: 'l1', reference: 'APT/2026/0001', kind: 'APPOINTMENT', issuedOn: '2026-12-01' }] } })
  const link = await screen.findByRole('link', { name: /APT\/2026\/0001/ })
  expect(link.getAttribute('href')).toBe('/api/v1/me/letters/l1/file')
})

test('only a file still waiting for HR can be taken back, and missing documents are shown', async () => {
  show(<MyDocumentsPage />, {
    '/api/v1/me/documents': {
      documents: [document({ id: 'd1', status: 'PENDING' }), document({ id: 'd2', title: 'Bill', status: 'VERIFIED' })],
      missing: [{ typeId: 't2', typeName: 'Identity documents' }],
      canManage: false,
      canVerify: false,
    },
  })
  expect(await screen.findByText('Waiting for HR')).toBeDefined()
  expect(screen.getByText('Accepted')).toBeDefined()
  expect(screen.getAllByRole('button', { name: 'Take back' })).toHaveLength(1)
  expect(screen.getByTestId('missing-documents').textContent).toContain('Identity documents')
})

test('my documents show the latest first, and a missing one opens the form on its own kind', async () => {
  show(<MyDocumentsPage />, {
    '/api/v1/me/documents': {
      documents: [document({ id: 'd1', title: 'Older', uploadedAt: '2026-12-01T10:00:00Z' }), document({ id: 'd2', title: 'Newer', uploadedAt: '2026-12-20T10:00:00Z' })],
      missing: [{ typeId: 't2', typeName: 'Identity documents' }],
      canManage: false,
      canVerify: false,
    },
    '/api/v1/me/document-types': [{ id: 't1', name: 'Address proof', hasExpiry: false }, { id: 't2', name: 'Identity documents', hasExpiry: true }],
  })
  await screen.findByText('Newer')
  expect(screen.getAllByRole('row').slice(1).map((row) => row.textContent?.includes('Newer'))).toEqual([true, false])
  fireEvent.click(screen.getByRole('button', { name: 'Add Identity documents' }))
  await screen.findByRole('option', { name: 'Identity documents' })
  expect((screen.getByRole('combobox') as HTMLSelectElement).value).toBe('t2')
})

test('the home summary shows nothing to someone with no employee record', async () => {
  show(<MySummary />, {})
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(screen.queryByTestId('my-summary')).toBeNull()
})

test('the home summary lists what needs attention', async () => {
  show(<MySummary />, {
    '/api/v1/employees/me': { id: 'e1', name: 'Asha Nair' },
    '/api/v1/me/summary': {
      employeeId: 'e1', name: 'Asha Nair', openRequests: 2, documentsWaiting: 1, documentsRejected: 0,
      expiringDocuments: [{ id: 'x', name: 'Identity documents', expiryDate: '2026-12-30', daysLeft: 11 }], recentLetters: [],
    },
  })
  const box = await screen.findByTestId('my-summary')
  expect(box.textContent).toContain('2 requests of yours are open')
  expect(box.textContent).toContain('1 document is waiting for HR to check')
  expect(box.textContent).toContain('Identity documents expires on')
})

test('a person with no announcements is told so', async () => {
  show(<AnnouncementsPage />, { '/api/v1/announcements/mine': [] })
  expect(await screen.findByText('No announcements yet.')).toBeDefined()
})

test('announcements are listed with unread ones marked new, and one opens with its message and its file', async () => {
  show(<AnnouncementsPage />, {
    '/api/v1/announcements/mine': [
      { id: 'a1', title: 'Fire drill', body: 'Friday at 10.', postedAt: '2026-12-18T10:00:00Z', fileName: 'plan.pdf', read: false },
      { id: 'a2', title: 'Holiday', body: 'Closed on Monday.', postedAt: '2026-12-10T10:00:00Z', read: true },
    ],
  })
  expect(await screen.findByText('Fire drill')).toBeDefined()
  expect(screen.getAllByText('New')).toHaveLength(1)
  // The latest stands on top, the others under it.
  expect(within(screen.getByTestId('latest-announcement')).getByText('Fire drill')).toBeDefined()
  expect(within(screen.getByRole('list')).getByRole('button', { name: 'Holiday' })).toBeDefined()
  // Nothing is opened, and so marked read, without a tap.
  const asked = () => vi.mocked(fetch).mock.calls.map(([request]) => new URL((request as Request).url).pathname)
  expect(asked()).not.toContain('/api/v1/announcements/a1/read')
  fireEvent.click(screen.getByRole('button', { name: /Fire drill/ }))
  const sheet = within(await screen.findByRole('dialog', { name: 'Fire drill' }))
  expect(sheet.getByText('Friday at 10.')).toBeDefined()
  expect(sheet.getByRole('link', { name: 'plan.pdf' }).getAttribute('href')).toBe('/api/v1/announcements/a1/file')
  await waitFor(() => expect(asked()).toContain('/api/v1/announcements/a1/read'))
})

test('the home summary points to unread announcements', async () => {
  show(<MySummary />, {
    '/api/v1/employees/me': { id: 'e1', firstName: 'Asha' },
    '/api/v1/me/summary': { employeeId: 'e1', name: 'Asha Nair', openRequests: 0, expiringDocuments: [], documentsWaiting: 0, documentsRejected: 0, unreadAnnouncements: 2, recentLetters: [] },
  })
  const link = await screen.findByRole('link', { name: '2 new announcements: read them' })
  expect(link.getAttribute('href')).toBe('/me/announcements')
  expect(screen.getByRole('link', { name: 'You have no open requests' }).getAttribute('href')).toBe('/me/requests')
})

test('home shows the five latest sign-ins until the person asks for all', async () => {
  show(<HomePage name="Asha Nair" email="asha@example.test" />, {
    '/api/v1/auth/me/sign-ins': [1, 2, 3, 4, 5, 6, 7].map((day) => ({ at: `2026-12-0${day}T09:00:00Z`, outcome: 'SUCCESS' })),
  })
  expect(await screen.findAllByText('Signed in')).toHaveLength(5)
  fireEvent.click(screen.getByRole('button', { name: 'Show all (7)' }))
  expect(screen.getAllByText('Signed in')).toHaveLength(7)
  expect(screen.queryByRole('button', { name: /Show all/ })).toBeNull()
})

test('the home summary is gone while self-service is off', async () => {
  show(<MySummary />, {
    '/api/v1/companies/mine': { ...EVERYTHING_ON, modules: ['documents', 'letters', 'policies'] },
    '/api/v1/employees/me': { id: 'e1', name: 'Asha Nair' },
  })
  await new Promise((resolve) => setTimeout(resolve, 20))
  expect(screen.queryByTestId('my-summary')).toBeNull()
  expect(vi.mocked(fetch).mock.calls.map(([request]) => new URL((request as Request).url).pathname)).not.toContain('/api/v1/me/summary')
})
