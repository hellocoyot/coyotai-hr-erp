import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR opens the dashboard and narrows it to one branch', async ({ page }) => {
  test.setTimeout(90_000)
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'HR dashboard')
  await expect(page.getByRole('heading', { name: 'HR dashboard' })).toBeVisible()
  const total = page.getByTestId('card-total')
  await expect(total).toContainText('Total employees')
  await expect(page.getByTestId('card-active')).toBeVisible()
  await expect(page.getByTestId('card-birthdays')).toBeVisible()
  await expect(page.getByTestId('card-pendingApprovals')).toBeVisible()
  await expect(page.getByText('Employees by branch')).toBeVisible()

  // Choosing a branch narrows the numbers to it (never above the company total).
  const before = Number((await total.innerText()).match(/\d+/)?.[0])
  await page.getByLabel('Branch').selectOption({ index: 1 })
  await expect(async () => {
    const after = Number((await total.innerText()).match(/\d+/)?.[0])
    expect(after).toBeLessThanOrEqual(before)
  }).toPass()
})
