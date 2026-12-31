import { expect, test } from '@playwright/test'

// Runs after login.spec.ts. Only looks at reports; the export entry it makes in the audit log is removed by `npm run e2e:clean`.
const shots = process.env.SCREENSHOT_DIR
const reports: [code: string, title: string, column: string, days: Record<string, string>][] = [
  ['attendance-register', 'Attendance register', 'Employee number', { 'Month: any day in it (blank: this month)': '2026-12-15' }],
  ['attendance-branches', 'Attendance by branch', 'People', { 'From day (blank: the first of the month)': '2026-12-01' }],
  ['attendance-late', 'Late and left early', 'Days late', { 'From day (blank: the first of the month)': '2026-12-01' }],
  ['overtime', 'Overtime', 'Approved (hours)', { 'From day (blank: the first of the month)': '2026-12-01' }],
  ['leave-departments', 'Leave by department', 'All leave (days)', { 'From day (blank: the first of the month)': '2026-04-01', 'Up to day (blank: the end of that month)': '2026-12-31' }],
  ['leave-history', 'Leave history', 'Balance after', { 'From day (blank: this month; for one person: everything)': '2026-04-01' }],
]

test('the attendance and leave reports open, fit a phone and can be downloaded', async ({ page }) => {
  test.setTimeout(90_000)
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /^Welcome/ })).toBeVisible()

  await page.goto('/reports')
  await expect(page.getByRole('heading', { name: 'Leave', level: 2 })).toBeVisible()
  if (shots) await page.screenshot({ path: `${shots}/reports-list.png`, fullPage: true })
  for (const [code, title, column, days] of reports) {
    await page.goto('/reports')
    await page.getByRole('link', { name: title, exact: true }).click()
    await expect(page.getByRole('heading', { name: title, level: 1 })).toBeVisible()
    for (const [label, day] of Object.entries(days)) await page.getByLabel(label).fill(day)
    await expect(page.getByRole('columnheader', { name: column })).toBeVisible()
    await expect(page.getByRole('status')).toContainText(/\d+ rows?/)
    // The table scrolls inside its card; the page itself is never wider than the phone.
    expect(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth), title).toBe(false)
    if (shots) {
      await page.waitForTimeout(500)
      await page.screenshot({ path: `${shots}/${code}-phone.png`, fullPage: true })
      await page.setViewportSize({ width: 1400, height: 900 })
      await page.waitForTimeout(300)
      await page.screenshot({ path: `${shots}/${code}-wide.png` })
      await page.setViewportSize({ width: 390, height: 844 })
    }
  }

  await page.goto('/reports/attendance-register')
  const download = page.waitForEvent('download')
  await page.getByRole('link', { name: 'Export to Excel' }).click()
  expect((await download).suggestedFilename()).toMatch(/^attendance-register-\d{4}-\d{2}-\d{2}\.xlsx$/)
})
