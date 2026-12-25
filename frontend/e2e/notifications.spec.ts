import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('the bell, personal notification choices and the company wording', async ({ page }) => {
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await page.getByRole('button', { name: /^Notifications \(\d+ unread\)$/ }).click()
  await expect(page.getByRole('heading', { name: 'Notifications' })).toBeVisible()
  await page.waitForTimeout(600)
  if (shots) await page.screenshot({ path: `${shots}/17-bell.png` })
  await page.getByRole('link', { name: 'Notification settings' }).click()

  await expect(page.getByRole('heading', { name: 'Notification settings' })).toBeVisible()
  const email = page.getByRole('listitem').filter({ hasText: 'General messages from your company' }).getByLabel('By email')
  const was = await email.isChecked()
  await email.click()
  await expect(email).toBeChecked({ checked: !was })
  await email.click()
  await expect(email).toBeChecked({ checked: was })

  await goTo(page, 'Notification messages')
  await expect(page.getByRole('heading', { name: 'General messages from your company' })).toBeVisible()
  await shot('18-wording')
  await page.getByRole('button', { name: 'Change: General messages from your company' }).click()
  await expect(page.getByText('You can use: {title}, {message}')).toBeVisible()
  await page.getByRole('button', { name: 'Cancel' }).click()
})
