import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password. The request it makes is cancelled and then
// removed by `npm run e2e:clean`; the first request waiting for the admin is only looked at (there must be one).
const shots = process.env.SCREENSHOT_DIR

test('approvals: the inbox, sending a request, cancelling it, and the chain settings', async ({ page }) => {
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /^Welcome/ })).toBeVisible()

  await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('dialog').getByRole('link', { name: /^Approvals/ }).click()
  await expect(page.getByRole('heading', { name: 'Approvals', level: 1 })).toBeVisible()
  const sample = page.getByRole('main').getByRole('listitem').getByRole('button').first()
  await expect(sample).toBeVisible()
  await page.waitForTimeout(400)
  await shot('19-approvals')
  await sample.click()
  await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Send back' })).toBeVisible()
  await page.waitForTimeout(600)
  await shot('20-approval-detail')
  await page.keyboard.press('Escape')

  // Send a request of our own. The admin cannot approve it, so it waits for someone else.
  const title = `Browser test request ${Date.now()}`
  await page.getByRole('button', { name: 'New request' }).click()
  await page.getByLabel('Title').fill(title)
  await page.getByLabel('Details').fill('Made by the browser test')
  await page.getByRole('button', { name: 'Send request' }).click()
  await expect(page.getByText('Request sent')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Cancel this request' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: 'Cancel this request' }).click()
  await expect(page.getByText('Request cancelled')).toBeVisible()
  await page.keyboard.press('Escape')
  await page.getByRole('tab', { name: /My requests/ }).click()
  const mine = page.getByRole('button', { name: new RegExp(title) })
  await expect(mine).toContainText('Cancelled')

  // The chain settings.
  await goTo(page, 'Approval chains')
  await expect(page.getByRole('heading', { name: 'General request' })).toBeVisible()
  // The company may or may not have saved its own chain, so accept either line.
  await expect(page.getByText(/Using (the standard|your own) chain\./).first()).toBeVisible()
  await shot('21-chains')
  // A chain opens to be changed.
  await page.getByRole('button', { name: /^Change: / }).first().click()
  await expect(page.getByLabel('Who decides').first()).toBeVisible()
  await page.getByRole('button', { name: 'Cancel' }).click()
  // Different steps for one kind of leave: added, seen in the list, and taken away again.
  await page.getByRole('button', { name: 'Add different steps: Leave', exact: true }).click()
  const form = page.getByRole('dialog', { name: 'Different steps: Leave' })
  await form.getByText('Kinds of leave:').click()
  await form.getByLabel('Loss of pay').check()
  await form.getByLabel('Who decides').first().selectOption('DEPARTMENT_HEAD')
  await page.waitForTimeout(400)
  await shot('22-chain-different-steps')
  await form.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Chain saved')).toBeVisible()
  const added = page.getByRole('list', { name: 'Different steps for some people: Leave', exact: true }).getByRole('listitem').filter({ hasText: /^For Loss of pay/ }).last()
  await expect(added).toContainText('The department head')
  await shot('23-chains-with-different-steps')
  await page.setViewportSize({ width: 1280, height: 900 })
  await added.scrollIntoViewIfNeeded()
  await shot('24-chains-wide')
  await page.setViewportSize({ width: 390, height: 844 })
  await added.getByRole('button', { name: /^Change: Leave/ }).click()
  await page.getByRole('button', { name: 'Remove these steps' }).click()
  await expect(page.getByText('Different steps removed')).toBeVisible()
  await expect(added).toHaveCount(0)
})
