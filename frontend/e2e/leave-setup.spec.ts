import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR adds a leave type and a policy from the ready-made set, changes a rule and sees it in the history', async ({ page }) => {
  test.setTimeout(90_000)
  const stamp = Date.now().toString().slice(-6)
  const typeName = `E2E Type ${stamp}`
  const policyName = `E2E Leave ${stamp}`

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'Leave types')
  await expect(page.getByText('Casual leave')).toBeVisible()
  await page.getByRole('button', { name: 'Add leave type' }).click()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('alert').first()).toBeVisible()
  await page.getByLabel('Name *').fill(typeName)
  await page.getByLabel('Short code *').fill(`T${stamp}`)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText(typeName)).toBeVisible()

  await goTo(page, 'Leave policies')
  await page.getByRole('button', { name: 'Add policy' }).click()
  await page.getByLabel('Name *').fill(policyName)
  await page.getByLabel(/Ready-made set for the country/).check()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: policyName })).toBeVisible()
  await expect(page.getByText('SAMPLE', { exact: true })).toBeVisible()
  await expect(page.getByText('18 days a year, given every month')).toBeVisible()

  await page.getByRole('button', { name: `Add: ${typeName}` }).click()
  await page.getByLabel('Days per year').fill('3')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('3 days a year, given every month')).toBeVisible()
  await expect(page.getByText(`${typeName} added`)).toBeVisible()

  await page.getByRole('button', { name: 'Confirm values' }).click()
  await expect(page.getByText('SAMPLE', { exact: true })).toBeHidden()

  // Nothing is wider than the phone's screen.
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true)

  // Leave the sample company as it was: the policy off, so people keep the policy they had.
  await page.getByRole('button', { name: 'Change name or people' }).click()
  await page.getByLabel(/Policy is in use/).uncheck()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Switched off')).toBeVisible()
})
