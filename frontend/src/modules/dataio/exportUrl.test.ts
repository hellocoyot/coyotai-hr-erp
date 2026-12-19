import { describe, expect, it } from 'vitest'
import { exportUrl } from './exportUrl'

describe('exportUrl', () => {
  it('asks for an Excel file with no filters', () => {
    expect(exportUrl('people')).toBe('/api/v1/reports/people/export?format=xlsx')
  })

  it('sends each filled filter with the f. prefix and leaves empty ones out', () => {
    const url = exportUrl('employees', { search: 'asha', department: '', branch: '4b1c', status: 'ACTIVE' })
    expect(url).toBe('/api/v1/reports/employees/export?format=xlsx&f.search=asha&f.branch=4b1c&f.status=ACTIVE')
  })

  it('escapes what people type', () => {
    expect(exportUrl('employees', { search: 'a&b=c' })).toContain('f.search=a%26b%3Dc')
  })
})
