import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR adds a shift and a holiday calendar with a holiday, and see it listed', async ({ page }) => {
  test.setTimeout(90_000)
  const stamp = Date.now().toString().slice(-6)
  const shiftName = `E2E Shift ${stamp}`
  const calendarName = `E2E Holidays ${stamp}`

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'Shifts')
  await page.getByRole('button', { name: 'Add shift' }).first().click()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('alert').first()).toBeVisible()
  await page.getByLabel('Name *').fill(shiftName)
  await page.getByLabel('Short code *').fill(`E${stamp}`)
  await page.getByLabel('Starts at').fill('09:00')
  await page.getByLabel('Ends at').fill('18:00')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: shiftName })).toBeVisible()

  await goTo(page, 'Holidays')
  await page.getByRole('button', { name: 'Add calendar' }).first().click()
  await page.getByLabel('Name *').fill(calendarName)
  await page.getByLabel('Year *').fill('2031')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  const card = page.locator('[data-slot="card"], li').filter({ hasText: calendarName }).first()
  await expect(card).toBeVisible()

  await card.getByRole('button', { name: 'Holidays', exact: true }).click()
  await page.getByLabel('Date *').fill('2031-03-14')
  await page.getByLabel('Name *').fill('E2E Founders day')
  await page.getByRole('button', { name: 'Add holiday', exact: true }).click()
  await expect(page.getByText('E2E Founders day')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(card).toContainText('1 holiday ·')
})
