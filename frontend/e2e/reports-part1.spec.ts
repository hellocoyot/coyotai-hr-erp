import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR runs the new joining, department and branch reports', async ({ page }) => {
  test.setTimeout(90_000)
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'Reports')
  await page.getByRole('link', { name: 'Employees by branch', exact: true }).click()
  const total = page.getByTestId('report-total')
  await expect(total).toBeVisible()
  await expect(total).toContainText('Total')
  await expect(total).toContainText('100')

  await page.getByRole('link', { name: 'All reports' }).click()
  await page.getByRole('link', { name: 'Employees by department', exact: true }).click()
  await expect(page.getByTestId('report-total')).toBeVisible()

  await page.getByRole('link', { name: 'All reports' }).click()
  await page.getByRole('link', { name: 'New joinings', exact: true }).click()
  await expect(page.getByRole('columnheader', { name: /Date of joining/ })).toBeVisible()
  await expect(page.getByTestId('report-total')).toHaveCount(0)
  // The date range is a filter; a wide range is accepted.
  await page.getByLabel('Joined from (blank: 30 days ago)').fill('2000-01-01')
  await expect(page.getByRole('status')).toContainText(/rows?/)
})
