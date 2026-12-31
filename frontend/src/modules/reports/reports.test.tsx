import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { ReportsPage } from './ReportsPage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

const columns = [
  { key: 'name', label: 'Branch', type: 'TEXT', byDefault: true },
  { key: 'total', label: 'Total employees', type: 'NUMBER', byDefault: true },
  { key: 'share', label: 'Share of total (%)', type: 'NUMBER', byDefault: true },
]
const info = { code: 'branch-wise', label: 'Employees by branch', columns, filters: [] }

function show(run: Record<string, unknown>, address = '/reports/branch-wise', list: unknown[] = [info], more: Record<string, unknown> = {}) {
  const replies: Record<string, unknown> = {
    '/api/v1/reports': list,
    '/api/v1/reports/branch-wise': info,
    '/api/v1/reports/branch-wise/run': run,
    '/api/v1/reports/branch-wise/saved': [],
    ...more,
  }
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request | string) => {
      // The report rows come from a plain fetch(url), the rest through the typed client (a Request).
      const reply = replies[new URL(typeof request === 'string' ? request : request.url, 'http://localhost').pathname]
      return reply === undefined ? new Response(null, { status: 404 }) : Response.json(reply)
    }),
  )
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[address]}>
        <Routes>
          <Route path="/reports/:code?" element={<ReportsPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

test('a report with a total line shows it below the rows, in bold, with numbers lined up', async () => {
  show({ columns, rows: [['Kochi', 2, 66.7], ['Pune', 1, 33.3]], total: 2, cutOff: false, totalRow: ['Total', 3, 100.0] })
  const total = await screen.findByTestId('report-total')
  expect(within(total).getByText('Total')).toBeDefined()
  expect(total.textContent).toContain('100')
  expect(screen.getByText('Kochi')).toBeDefined()
  expect(await screen.findByText('2 rows')).toBeDefined() // the total line is not counted as a row
})

test('a report without a total line shows none', async () => {
  show({ columns, rows: [['Kochi', 2, 66.7]], total: 1, cutOff: false })
  await screen.findByText('Kochi')
  expect(screen.queryByTestId('report-total')).toBeNull()
})

test('the reports stand by subject, and one the app does not know yet is not lost', async () => {
  const named = (code: string, label: string) => ({ ...info, code, label })
  show({ columns, rows: [], total: 0, cutOff: false }, '/reports', [named('audit-log', 'Audit log'), info, named('brand-new', 'Brand new report'), named('employees', 'Employees')])
  expect(await screen.findByRole('link', { name: 'Employees by branch' })).toBeDefined()
  expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual(['People', 'Access and security', 'Company setup'])
  expect(screen.getByRole('link', { name: 'Brand new report' }).getAttribute('href')).toBe('/reports/brand-new')
  // Each report says what it is for; one without a note yet lists what it shows.
  expect(screen.getByText('How many people each branch has')).toBeDefined()
  expect(screen.getByText('Branch, Total employees, Share of total (%)')).toBeDefined()
  fireEvent.click(screen.getByRole('link', { name: 'Employees by branch' }))
  expect(await screen.findByRole('heading', { level: 1, name: 'Employees by branch' })).toBeDefined()
  expect(screen.getByRole('link', { name: 'All reports' }).getAttribute('href')).toBe('/reports')
})

test('a report about people can be narrowed to one person, also from a saved view', async () => {
  const punches = { ...info, code: 'punches', label: 'Punches', filters: [{ name: 'employee', label: 'Person', type: 'PERSON', options: [] }] }
  show({}, '/reports/punches', [punches], {
    '/api/v1/reports/punches': punches,
    '/api/v1/reports/punches/run': { columns, rows: [], total: 0, cutOff: false },
    '/api/v1/reports/punches/saved': [{ id: 's1', name: 'Only Asha', filters: { employee: 'e1' }, columns: [] }],
    '/api/v1/companies/mine': { permissions: ['employee.view'], modules: [], companies: [] },
    '/api/v1/employees': { items: [{ id: 'e2', name: 'Ravi Menon', employeeNumber: 'TST-2', status: 'ACTIVE' }], total: 1 },
    '/api/v1/employees/e1': { id: 'e1', name: 'Asha Nair', employeeNumber: 'TST-1' },
  })
  const box = await screen.findByRole<HTMLInputElement>('combobox', { name: 'Person' })
  const inFile = () => new URL(screen.getByRole('link', { name: 'Export to Excel' }).getAttribute('href')!, 'http://localhost').searchParams.get('f.employee')
  await screen.findByRole('button', { name: 'Only Asha' })
  fireEvent.click(box)
  fireEvent.click(await screen.findByRole('option', { name: /Ravi Menon/ }))
  expect(box.value).toBe('Ravi Menon (TST-2)')
  expect(inFile()).toBe('e2')
  fireEvent.click(screen.getByRole('button', { name: 'Only Asha' }))
  await waitFor(() => expect(box.value).toBe('Asha Nair (TST-1)'))
  expect(inFile()).toBe('e1')
})

test('the attendance and leave reports have groups of their own, and the register explains its letters', async () => {
  const named = (code: string, label: string) => ({ ...info, code, label })
  const register = named('attendance-register', 'Attendance register')
  show({}, '/reports', [named('leave-history', 'Leave history'), named('overtime', 'Overtime'), register, named('leave-requests', 'Leave'), named('leave-departments', 'Leave by department'), named('attendance-late', 'Late and left early'), named('attendance-branches', 'Attendance by branch')], {
    '/api/v1/reports/attendance-register/run': { columns, rows: [], total: 0, cutOff: false },
    '/api/v1/reports/attendance-register/saved': [],
  })
  await screen.findByRole('link', { name: 'Overtime' })
  expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual(['Attendance', 'Leave'])
  expect(screen.getAllByRole('link').map((l) => l.getAttribute('href'))).toEqual(
    ['attendance-register', 'attendance-branches', 'attendance-late', 'overtime', 'leave-requests', 'leave-departments', 'leave-history'].map((code) => `/reports/${code}`),
  )
  expect(screen.getByText(/one letter for each day of the month/)).toBeDefined()
  fireEvent.click(screen.getByRole('link', { name: 'Attendance register' }))
  expect(await screen.findByText(/WO weekly off.*L\/A half a day of leave, the other half absent/)).toBeDefined()
})
