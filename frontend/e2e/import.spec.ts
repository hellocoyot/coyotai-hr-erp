import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts. Imports two made-up departments from a small Excel file; `npm run e2e:clean` removes them.
const shots = process.env.SCREENSHOT_DIR

test('import departments from an Excel file', async ({ page }) => {
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /^Welcome/ })).toBeVisible()

  await goTo(page, 'Departments')
  await page.getByRole('button', { name: 'Import from Excel' }).click()
  await expect(page.getByRole('heading', { name: 'Import Departments from Excel' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Download template' })).toBeVisible()

  // A file that is not a spreadsheet is refused as a whole.
  await page.getByLabel('Excel file').setInputFiles({ name: 'bad.xlsx', mimeType: 'application/octet-stream', buffer: Buffer.from('not excel') })
  await expect(page.getByRole('alert')).toContainText('not allowed')

  await page.getByLabel('Excel file').setInputFiles('e2e/fixtures/departments.xlsx')
  const result = page.getByRole('region', { name: 'Result of the check' })
  await expect(result).toContainText('2 rows')
  await expect(result).toContainText('0 problems')
  await page.waitForTimeout(500)
  if (shots) await page.screenshot({ path: `${shots}/22-import.png`, fullPage: true })
  await page.getByRole('button', { name: 'Import 2 rows' }).click()
  await expect(page.getByText('Imported 2, skipped 0')).toBeVisible()
  await expect(page.getByRole('listitem').filter({ hasText: 'Nursing 900002' })).toContainText('Part of Nursing 900001')

  // Importing the same file again: both are already there, so they are skipped.
  await page.getByRole('button', { name: 'Import from Excel' }).click()
  await page.getByLabel('Excel file').setInputFiles('e2e/fixtures/departments.xlsx')
  await expect(page.getByRole('region', { name: 'Result of the check' })).toContainText('2 already there')
})
