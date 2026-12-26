import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.6: a new employee asks for half a day of leave, the Company admin (nobody is their manager)
// approves the first step, and the person withdraws it while it waits for the HR manager. Needs a leave
// policy with sick leave that covers the Kochi branch.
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

/** Two or three days from now and not a Sunday, so it has not begun. */
function soon(): string {
  const d = new Date(Date.now() + 2 * 24 * 3600 * 1000)
  if (d.getDay() === 0) d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
/** The balances are those of this leave year, so leave in the next one does not show in them. */
const thisYear = soon().slice(0, 4) === String(new Date().getFullYear())

test('an employee asks for leave, the first step is approved, and it is withdrawn', async ({ page, request }) => {
  test.setTimeout(75_000)
  page.setDefaultTimeout(10_000)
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

  await openMenu(page, 'My leave')
  await expect(page.getByRole('heading', { name: 'My leave' })).toBeVisible()
  await fitsPhone(page)
  // The colleagues who are away: a month of names, for the own department and branch.
  await page.getByRole('button', { name: 'Who is away' }).click()
  await expect(page.getByRole('dialog').getByText(/Approved leave only/)).toBeVisible()
  await fitsPhone(page)
  await page.screenshot({ path: 'test-results/who-is-away.png' })
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Ask for leave' }).click()
  await page.getByLabel('Kind of leave').selectOption({ label: 'Sick leave' })
  await page.getByLabel('First day').fill(soon())
  await page.getByLabel('How much of the day').selectOption({ label: 'First half' })
  await expect(page.getByText('This takes 0.5 days.')).toBeVisible()
  await page.getByLabel('Reason').fill(`E2E leave ${stamp}`)
  await fitsPhone(page)
  await page.getByRole('button', { name: 'Send for approval' }).click()
  await expect(page.getByText('Your leave request was sent.')).toBeVisible()
  await expect(page.getByText('Waiting', { exact: true })).toBeVisible()
  if (thisYear) await expect(page.getByText('0.5 days waiting')).toBeVisible()
  await signOut(page)

  // The Company admin sees the facts and approves the first step.
  await signIn(page, 'admin@example.test')
  await page.goto('/approvals')
  await page.getByRole('listitem').filter({ hasText: `${first} Tester` }).getByText(/^Sick leave: /).click()
  await expect(page.getByText(`E2E leave ${stamp}`)).toBeVisible()
  await expect(page.getByText('Balance after this leave')).toBeVisible()
  await expect(page.getByText('Also away')).toBeVisible()
  await fitsPhone(page)
  await page.getByRole('button', { name: 'Approve', exact: true }).click()
  await expect(page.getByText('Approved', { exact: true }).first()).toBeVisible()
  await page.goto('/')
  await signOut(page)

  // Now it waits for the HR manager. The person withdraws it, and has the half day back.
  await signIn(page, email)
  await openMenu(page, 'My leave')
  await page.getByRole('button', { name: 'Sick leave', exact: true }).click()
  await fitsPhone(page)
  await page.getByRole('button', { name: 'Withdraw', exact: true }).click()
  await expect(page.getByText('The request was withdrawn.')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByText('Withdrawn', { exact: true })).toBeVisible()
  await expect(page.getByText('0.5 days waiting')).toHaveCount(0)
})
