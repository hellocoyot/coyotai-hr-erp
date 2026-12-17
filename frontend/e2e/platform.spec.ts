import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('platform admin adds a company, suspends it and looks inside', async ({ page }) => {
  const stamp = Date.now().toString().slice(-6)
  const name = `Test Co ${stamp}`
  const shot = async (file: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${file}.png`, fullPage: true })
  }

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await goTo(page, 'Companies')
  await page.getByRole('button', { name: 'New company' }).click()
  await page.getByLabel('Company name').fill(name)
  await page.getByLabel('Full name').fill('Test Owner')
  await page.getByLabel('Email', { exact: true }).last().fill(`owner${stamp}@example.test`)
  await shot('8-new-company')
  await page.getByRole('button', { name: 'Create company' }).click()
  await expect(page.getByRole('dialog')).toHaveCount(0)

  await page.getByLabel('Search companies').fill(name)
  await page.getByRole('link', { name: new RegExp(name) }).click()
  await expect(page.getByRole('heading', { name })).toBeVisible()
  await shot('9-company')

  await page.getByRole('button', { name: 'Suspend' }).click()
  await expect(page.getByRole('button', { name: 'Reactivate' })).toBeVisible()
  await page.getByRole('button', { name: 'Reactivate' }).click()
  await expect(page.getByRole('button', { name: 'Suspend' })).toBeVisible()

  await page.getByRole('button', { name: 'View as company' }).click()
  await page.getByLabel('Reason for looking').fill('Checking the setup for a support call')
  await page.getByRole('button', { name: 'Start viewing' }).click()
  await expect(page.getByRole('status')).toContainText(`Viewing ${name}.`)
  await shot('10-viewing')
  await page.getByRole('button', { name: 'Stop viewing' }).click()
  await expect(page.getByRole('status')).toHaveCount(0)
  await expect(page.getByRole('heading', { name: 'Companies' })).toBeVisible()

  // The scheduled jobs are listed for the platform.
  await goTo(page, 'Scheduled jobs')
  await expect(page.getByRole('heading', { name: 'identity.token-cleanup' })).toBeVisible()
  await shot('16-jobs')

  // The platform team: add a support person, make them an admin, then remove them.
  await goTo(page, 'Platform users')
  await page.getByRole('button', { name: 'Add a person' }).click()
  await page.getByLabel('Full name').fill('Test Support')
  await page.getByLabel('Email', { exact: true }).last().fill(`support${stamp}@example.test`)
  await shot('11-add-platform-user')
  await page.getByRole('button', { name: 'Add a person' }).last().click()
  const row = page.getByRole('listitem').filter({ hasText: `support${stamp}@example.test` })
  await expect(row).toBeVisible()
  await expect(row.getByRole('combobox')).toHaveValue('SUPPORT')
  await row.getByRole('combobox').selectOption('ADMIN')
  await expect(row.getByRole('combobox')).toHaveValue('ADMIN')
  await shot('12-platform-users')
  await row.getByRole('button', { name: 'Remove' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: 'Remove' }).click()
  await expect(row).toHaveCount(0)
})
