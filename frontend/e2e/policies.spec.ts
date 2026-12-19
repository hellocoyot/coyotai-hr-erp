import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const pdf = (name: string) => ({ name, mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF') })

test('HR adds a company policy, replaces its file and switches it off', async ({ page }) => {
  test.setTimeout(90_000)
  const stamp = Date.now().toString().slice(-6)
  const title = `E2E Policy ${stamp}`

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'Policies')
  await page.getByRole('button', { name: 'Add a policy' }).click()
  // A title and a file are needed.
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('alert').first()).toBeVisible()
  await page.getByLabel('Title').fill(title)
  await page.getByLabel('Short note (optional)').fill('Read once a year')
  await page.getByLabel('File', { exact: true }).setInputFiles(pdf('e2e-policy.pdf'))
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  const card = page.locator('[data-slot="card"]', { hasText: title })
  await expect(card).toContainText('Everyone in the company')
  await expect(card).toContainText('e2e-policy.pdf')

  await card.getByRole('button', { name: 'Replace file' }).click()
  await page.getByLabel('File', { exact: true }).setInputFiles(pdf('e2e-policy-2.pdf'))
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(card).toContainText('e2e-policy-2.pdf')
  await expect(card).toContainText('1 older file')

  await card.getByRole('button', { name: 'Switch off' }).click()
  await expect(card).toContainText('Switched off')
})
