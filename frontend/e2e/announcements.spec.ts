import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR posts an announcement, changes it, sees who has read it and switches it off', async ({ page }) => {
  test.setTimeout(90_000)
  const stamp = Date.now().toString().slice(-6)
  const title = `E2E Announcement ${stamp}`

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'Announcements')
  await page.getByRole('button', { name: 'Post an announcement' }).click()
  // A title and a message are needed.
  await page.getByRole('button', { name: 'Post', exact: true }).click()
  await expect(page.getByRole('alert').first()).toBeVisible()
  await page.getByLabel('Title').fill(title)
  await page.getByLabel('Message *').fill('The office is closed on Monday.')
  await page.getByRole('button', { name: 'Post', exact: true }).click()
  const card = page.locator('[data-slot="card"]', { hasText: title })
  await expect(card).toContainText('Everyone in the company')
  await expect(card).toContainText(/of \d+ have read it/)

  await card.getByRole('button', { name: 'Who has read it' }).click()
  await expect(page.getByRole('heading', { name: /^Not read yet/ })).toBeVisible()
  await page.keyboard.press('Escape')

  await card.getByRole('button', { name: 'Change' }).click()
  await page.getByLabel('Message *').fill('The office is closed on Monday and Tuesday.')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(card).toContainText('Monday and Tuesday')

  await card.getByRole('button', { name: 'Switch off' }).click()
  await expect(card).toContainText('Switched off')
})
