import { expect, test } from '@playwright/test'

// Runs after login.spec.ts. The view it saves is removed again; the export entries it makes in the audit log are
// removed by `npm run e2e:clean`.
const shots = process.env.SCREENSHOT_DIR

test('reports: run, filter, choose columns, download and save a view', async ({ page }) => {
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /^Welcome/ })).toBeVisible()

  await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('dialog').getByRole('link', { name: 'Reports', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Reports', level: 1 })).toBeVisible()
  await page.getByRole('link', { name: 'Departments', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Departments', level: 1 })).toBeVisible()
  const table = page.getByRole('table')
  await expect(table.getByRole('columnheader', { name: 'Department' })).toBeVisible()
  await expect(page.getByRole('status')).toContainText('rows')
  await page.waitForTimeout(400)
  if (shots) await page.screenshot({ path: `${shots}/23-reports.png`, fullPage: true })

  // A filter that matches nothing.
  await page.getByLabel('Name contains').fill('zzzz-nothing')
  await expect(page.getByText('Nothing matches these filters.')).toBeVisible()
  await page.getByLabel('Name contains').fill('')
  await expect(page.getByText('Nothing matches these filters.')).toHaveCount(0)

  // Take a column away.
  await page.getByText('Choose and order the columns').click()
  await page.getByRole('checkbox', { name: 'Status' }).uncheck()
  await expect(table.getByRole('columnheader', { name: 'Status' })).toHaveCount(0)
  await page.getByRole('checkbox', { name: 'Status' }).check()
  await expect(table.getByRole('columnheader', { name: 'Status' })).toBeVisible()

  // Download the Excel file.
  const download = page.waitForEvent('download')
  await page.getByRole('link', { name: 'Export to Excel' }).click()
  const file = await download
  expect(file.suggestedFilename()).toMatch(/^departments-\d{4}-\d{2}-\d{2}\.xlsx$/)

  // Save a view and remove it again.
  const name = `E2E view ${Date.now()}`
  await page.getByLabel('Save this view as').fill(name)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Saved', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name, exact: true })).toBeVisible()
  await page.getByRole('button', { name: `Remove ${name}` }).click()
  await expect(page.getByRole('button', { name, exact: true })).toHaveCount(0)
})
