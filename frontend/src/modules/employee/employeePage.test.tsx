import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { EmployeePage } from './EmployeePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const named = (name: string) => ({ id: name, name })
const job = {
  canEdit: true,
  dateOfJoining: '2022-04-01',
  current: {
    validFrom: '2024-04-01', designation: named('Nurse'), department: named('Ward'), branch: named('Kochi'), legalEntity: named('Sample Pvt Ltd'),
    employmentType: named('Permanent'), employmentStatus: 'ON_NOTICE',
  },
}
const record = { kind: 'DISCIPLINARY', active: true, enteredBy: 'Demo HR', version: 0 }
const records = [
  { ...record, id: 'r2', date: '2026-12-02', title: 'Taken back', active: false, withdrawnBy: 'Demo HR', withdrawnAt: '2026-12-03T05:00:00Z' },
  { ...record, id: 'r1', date: '2026-12-01', title: 'Verbal warning' },
  { ...record, id: 'r3', kind: 'PERFORMANCE', date: '2026-10-01', title: 'Half-year review', rating: 'EXCEEDS' },
]
const file = { typeId: 't1', typeName: 'Identity documents', status: 'VERIFIED', active: true, confidential: false, olderFiles: [], uploadedBy: 'Demo HR', version: 0 }
const documents = {
  canManage: true, canVerify: true, missing: [{ typeId: 't2', typeName: 'Address proof' }],
  documents: [
    { ...file, id: 'd1', fileName: 'old.pdf', uploadedAt: '2026-10-01T05:00:00Z' },
    { ...file, id: 'd2', fileName: 'withdrawn.pdf', uploadedAt: '2026-12-20T05:00:00Z', active: false },
    { ...file, id: 'd3', fileName: 'new.pdf', uploadedAt: '2026-12-01T05:00:00Z', status: 'PENDING' },
  ],
}

function show(tab: string, over: { own?: boolean; canEdit?: boolean; records?: Response } = {}) {
  const asked: string[] = []
  const replies: Record<string, unknown> = {
    '/api/v1/companies/mine': { permissions: ['employee.edit', 'employee.history_view', 'employee.documents_view', 'employee.records_manage', 'letters.generate'], modules: ['documents', 'letters'] },
    '/api/v1/employees/e1': { id: 'e1', name: 'Asha Nair', employeeNumber: 'T-1', gender: 'FEMALE', customValues: {}, own: over.own ?? false, canEdit: over.canEdit ?? true, hasLogin: true },
    '/api/v1/employees/e1/job': job,
    '/api/v1/employees/e1/records': records,
    '/api/v1/employees/e1/documents': documents,
    '/api/v1/employees/e1/history': { lines: [{ kind: 'PAY_REVISED', date: '2025-04-01', from: 'INR 780000.00', to: 'INR 960000.00', upcoming: false }] },
  }
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const path = new URL(request.url).pathname
      asked.push(path)
      if (path.endsWith('/records') && over.records) return over.records
      return replies[path] === undefined ? new Response(null, { status: 404 }) : Response.json(replies[path])
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[`/people/employees/e1?tab=${tab}`]}>
        <Routes>
          <Route path="/people/employees/:id" element={<EmployeePage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return asked
}

test('the band at the top says who the person is, with their job and a status that is not Active', async () => {
  show('personal')
  expect(await screen.findByRole('heading', { level: 1, name: 'Asha Nair' })).toBeDefined()
  expect(await screen.findByText('Nurse · Ward')).toBeDefined()
  expect(screen.getByText('On notice')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Edit details' })).toBeDefined()
})

test('records: two lists with their own button, and a withdrawn entry goes to the end', async () => {
  show('records')
  expect(await screen.findByText('Verbal warning')).toBeDefined()
  expect(screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual(['Verbal warning', 'Taken back', 'Half-year review'])
  expect(screen.getByText('Withdrawn')).toBeDefined()
  fireEvent.click(screen.getByRole('button', { name: 'Add entry: performance' }))
  const panel = within(await screen.findByRole('dialog'))
  expect(panel.getByRole('heading', { name: 'Add performance entry for Asha Nair' })).toBeDefined()
  expect(panel.getByLabelText('Rating')).toBeDefined()
})

test('records about yourself: the page says who looks after them instead of an error, and does not ask for them', async () => {
  const asked = show('records', { own: true, canEdit: false })
  expect(await screen.findByText(/These are records about you/)).toBeDefined()
  expect(screen.queryByText('Something went wrong. Please try again.')).toBeNull()
  expect(asked.some((path) => path.endsWith('/records'))).toBe(false)
})

test('a Company admin still opens their own records', async () => {
  show('records', { own: true, canEdit: true })
  expect(await screen.findByText('Verbal warning')).toBeDefined()
})

test('records that are refused or fail say so in words, with a way to try again', async () => {
  show('records', { records: new Response(null, { status: 403 }) })
  expect(await screen.findByText('You are not allowed to see the records of this person.')).toBeDefined()
  cleanup()
  show('records', { records: new Response(null, { status: 500 }) })
  expect(await screen.findByText('The records could not be loaded.')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Try again' })).toBeDefined()
})

test('documents: one list with the latest on top; checking is in sight, the rest opens with More', async () => {
  show('documents')
  expect(await screen.findByText('new.pdf')).toBeDefined()
  expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual(['Documents', 'new.pdf', 'old.pdf', 'withdrawn.pdf'])
  expect(screen.getByTestId('missing-documents').textContent).toContain('Address proof')
  expect(screen.getAllByRole('button', { name: 'Verify' })).toHaveLength(1)
  expect(screen.queryByRole('button', { name: 'Replace file' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'More for old.pdf' }))
  expect(screen.getByRole('button', { name: 'Replace file' })).toBeDefined()
  expect(screen.queryByRole('button', { name: 'More for withdrawn.pdf' })).toBeNull()
})

test('history writes pay amounts the way people read them', async () => {
  show('history')
  expect(await screen.findByText('Pay revised from ₹780,000.00 to ₹960,000.00 a year')).toBeDefined()
})
