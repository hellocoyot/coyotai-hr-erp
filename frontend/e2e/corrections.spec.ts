import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.4: a new employee asks for a forgotten day to be corrected, and the Company admin (nobody is their
// manager) approves it; the day is then worked out from the added punches.
const password = 'quiet-river-stone-58'
const mail = 'http://localhost:8025/api/v1'
async function signIn(page: Page, email: string) {
  await page.goto('/')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: /^Account menu for/ }).click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
}

/** The page must fit a phone: nothing may push it wider than the screen. */
async function fitsPhone(page: Page) {
  const wider = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
  expect(wider).toBe(false)
}

async function openMenu(page: Page, name: string) {
  await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('dialog').getByRole('link', { name, exact: true }).click()
}

function yesterday(): string {
  const d = new Date(Date.now() - 24 * 3600 * 1000)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

test('an employee asks for a correction and it is approved', async ({ page, request }) => {
  test.setTimeout(180_000)
  const stamp = Date.now().toString().slice(-6)
  const first = `E2E${stamp}`
  const email = `person${stamp}@example.test`
  await signIn(page, 'admin@example.test')
  // A new employee with a job at that branch, invited to sign in.
  await goTo(page, 'Employees')
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('First name').fill(first)
  await page.getByLabel('Last name').fill('Tester')
  await page.getByLabel('Date of birth').fill('1990-04-12')
  await page.getByLabel('Gender').selectOption('FEMALE')
  await page.getByLabel('Contact number').fill('+91 98765 43210')
  await page.getByLabel('Work email', { exact: true }).fill(email)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `${first} Tester` })).toBeVisible()
  await page.getByRole('tab', { name: 'Job' }).click()
  await page.getByRole('button', { name: 'Add job details' }).click()
  await page.getByLabel('Date of joining').fill('2026-01-15')
  await page.getByLabel('Effective from').fill('2026-01-15')
  await page.getByLabel('Job title *').selectOption({ index: 1 })
  await page.getByLabel('Department *').selectOption({ index: 1 })
  await page.getByLabel('Branch *').selectOption({ label: 'Kochi Main Hospital' })
  await page.getByLabel('Employment type *').selectOption({ label: 'Permanent' })
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('main').getByText('Active', { exact: true })).toBeVisible()
  // A day shift, whatever the branch has: on a night shift 09:00 belongs to the next morning, which may still be to come.
  await page.locator('[data-slot="card"]').filter({ has: page.getByRole('heading', { name: 'Shift', exact: true }) }).getByRole('button', { name: 'Change' }).click()
  await page.getByRole('dialog').getByLabel('Shift').selectOption({ label: 'Day shift (09:00–18:00)' })
  await page.getByRole('dialog').getByLabel('Starts on *').fill(yesterday())
  await page.getByRole('dialog').getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(/^Day shift · 09:00–18:00$/)).toBeVisible()
  await page.getByRole('tab', { name: 'Access' }).click()
  await page.getByRole('button', { name: 'Invite to sign in' }).click()
  await expect(page.getByText(`Invitation sent to ${email}`, { exact: true })).toBeVisible()
  await signOut(page)

  // The employee opens the emailed link, sets a password and signs in.
  const message = await expect
    .poll(async () => (await (await request.get(`${mail}/search?query=to:${email}`)).json()).messages[0]?.ID as string | undefined, { timeout: 15_000 })
    .toBeTruthy()
    .then(async () => (await (await request.get(`${mail}/search?query=to:${email}`)).json()).messages[0].ID as string)
  const text = (await (await request.get(`${mail}/message/${message}`)).json()).Text as string
  const link = new URL(text.match(/http\S+#token=\S+/)![0])
  await page.goto(`${link.pathname}${link.search}${link.hash}`)
  await page.getByLabel('New password').fill(password)
  await page.getByRole('button', { name: 'Save password' }).click()
  await expect(page.getByRole('status')).toContainText('Password saved')
  await signIn(page, email)

  // The employee asks for yesterday's punches to be added.
  await openMenu(page, 'My attendance')
  await page.getByRole('button', { name: 'Ask for a correction' }).first().click()
  await page.getByLabel('Day', { exact: true }).fill(yesterday())
  await expect(page.getByText('No punches on this day.')).toBeVisible()
  for (const [kind, time] of [['IN', '09:00'], ['OUT', '18:00']]) {
    await page.getByRole('button', { name: 'Add a punch' }).click()
    await page.getByLabel('In or out').last().selectOption(kind)
    await page.getByLabel('Time', { exact: true }).last().fill(time)
  }
  // The date picked for each time is shown beside it.
  await expect(page.getByText(/^(09:00|9:00 AM) on /)).toBeVisible()
  await expect(page.getByText(/^(18:00|6:00 PM) on /)).toBeVisible()
  await page.getByLabel('Reason').fill(`E2E correction ${stamp}`)
  await fitsPhone(page)
  await page.getByRole('button', { name: 'Send for approval' }).click()
  await expect(page.getByText('Request sent.')).toBeVisible()
  await signOut(page)

  // The Company admin approves it.
  await signIn(page, 'admin@example.test')
  await page.goto('/approvals')
  await page.getByText(/^Attendance request for /).first().click()
  await expect(page.getByText(`E2E correction ${stamp}`)).toBeVisible()
  await expect(page.getByText('Add in 09:00, Add out 18:00')).toBeVisible()
  await expect(page.getByText('Not calculated yet')).toHaveCount(0)
  await fitsPhone(page)
  await page.getByRole('button', { name: 'Approve', exact: true }).click()
  await expect(page.getByText('Approved', { exact: true }).first()).toBeVisible()
  await page.goto('/') // closes the request panel

  // The day is now worked out from those punches; the new rules fit a phone.
  await goTo(page, 'Attendance rules')
  await expect(page.getByLabel('Most requests a person may send for one month (0 = no limit)')).toBeVisible()
  await fitsPhone(page)
  await signOut(page)
  await signIn(page, email)
  await openMenu(page, 'My attendance')
  await page.getByRole('button', { name: 'List', exact: true }).click()
  await expect(page.getByText(/Worked 8h 00m/).first()).toBeVisible()
  await fitsPhone(page)
})
