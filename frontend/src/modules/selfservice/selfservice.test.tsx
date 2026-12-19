import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { AnnouncementsPage } from './AnnouncementsPage'
import { MyDocumentsPage } from './MyDocumentsPage'
import { MyLettersPage } from './MyLettersPage'
import { MySummary } from './MySummary'
import { PoliciesPage } from './PoliciesPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

/** Renders a page with the server's answers replaced; anything not listed is "not found". */
function show(page: React.ReactNode, replies: Record<string, unknown>) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const reply = replies[new URL(request.url).pathname]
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

test('the announcements page is empty until announcements exist', () => {
  show(<AnnouncementsPage />, {})
  expect(screen.getByText('No announcements yet.')).toBeDefined()
})
