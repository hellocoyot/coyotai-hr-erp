import { expect, test } from '@playwright/test'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('invite a person, make a role and give it to them', async ({ page }) => {
  const stamp = Date.now().toString().slice(-6)
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('link', { name: 'Company setup' }).click()

  await page.getByRole('link', { name: 'Roles' }).click()
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Coordinator ${stamp}`)
  await page.getByLabel('See company setup').check()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(`Coordinator ${stamp}`)).toBeVisible()

  await page.getByRole('link', { name: 'People' }).click()
  await page.getByLabel('Full name').fill(`Test Person ${stamp}`)
  await page.getByLabel('Email').fill(`person${stamp}@example.test`)
  await page.getByRole('button', { name: 'Send invitation' }).click()
  const row = page.getByRole('listitem').filter({ hasText: `person${stamp}@example.test` })
  await expect(row).toContainText('Employee only')

  await row.getByRole('button', { name: 'Change roles' }).click()
  await page.getByLabel('HR executive', { exact: true }).check()
  await page.getByLabel(`Coordinator ${stamp}`, { exact: true }).check()
  await shot('6-change-roles')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(row).toContainText(`HR executive, Coordinator ${stamp}`)
  await shot('7-people')

  // The only company admin cannot take that role away from themself.
  const self = page.getByRole('listitem').filter({ hasText: 'admin@example.test' })
  await self.getByRole('button', { name: 'Change roles' }).click()
  await page.getByLabel('Company admin', { exact: true }).uncheck()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('alert')).toContainText('at least one company admin')
})
