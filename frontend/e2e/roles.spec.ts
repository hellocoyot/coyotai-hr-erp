import { expect, test } from '@playwright/test'
import { goTo } from './menu'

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
  await goTo(page, 'Roles')
  await page.getByRole('button', { name: 'Make your own role' }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Coordinator ${stamp}`)
  await page.getByLabel('Give people their shift').check()
  // What it needs to work is ticked with it.
  await expect(page.getByLabel('See employees')).toBeChecked()
  await expect(page.getByLabel('See company setup')).toBeChecked()
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('listitem').filter({ hasText: `Coordinator ${stamp}` })).toBeVisible()

  await goTo(page, 'Users and access')
  await page.getByRole('button', { name: 'Invite a person' }).click()
  await page.getByLabel('Full name').fill(`Test Person ${stamp}`)
  await page.getByLabel('Email', { exact: true }).fill(`person${stamp}@example.test`)
  await page.getByRole('button', { name: 'Send invitation' }).click()
  const row = page.getByRole('listitem').filter({ hasText: `person${stamp}@example.test` })
  await expect(row).toContainText('Employee only')

  await row.getByRole('button', { name: 'Change roles' }).click()
  await page.getByLabel('HR executive', { exact: true }).check()
  await page.getByLabel(`Coordinator ${stamp}`, { exact: true }).check()
  await shot('6-change-roles')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(row).toContainText('HR executive')
  await expect(row).toContainText(`Coordinator ${stamp}`)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await shot('7-people-phone')
  await page.setViewportSize({ width: 1280, height: 800 })
  await shot('8-people-computer')
  await page.setViewportSize({ width: 390, height: 844 })

  // Removing asks first, and a removed person can be invited again.
  await row.getByRole('button', { name: 'Remove' }).click()
  await shot('9-confirm')
  await page.getByRole('alertdialog').getByRole('button', { name: 'Remove' }).click()
  await expect(row).toContainText('Removed')
  await row.getByRole('button', { name: 'Invite again' }).click()
  await expect(row).toContainText('Employee only')
})
