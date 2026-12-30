import { expect, test, type APIRequestContext, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.7, at phone width: everything an employee does for themself, and what a manager who is not HR does for their team.
const password = 'quiet-river-stone-58'
const mail = 'http://localhost:8025/api/v1'
const stamp = Date.now().toString().slice(-6)
const boss = { first: `E2E${stamp}1`, email: `person${stamp}1@example.test` }
const staff = { first: `E2E${stamp}2`, email: `person${stamp}2@example.test` }

const written = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
/** The nearest Monday to Friday after a day, or before it. */
function workday(from: Date, step: 1 | -1): Date {
  const d = new Date(from)
  do d.setDate(d.getDate() + step)
  while (d.getDay() === 0 || d.getDay() === 6)
  return d
}
const forgotten = workday(new Date(), -1)
const busy = workday(new Date(), 1) // extra work
const away = workday(busy, 1) // leave

async function signIn(page: Page, email: string) {
  await page.goto('/')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()
}

async function signOut(page: Page) {
  await page.goto('/')
  await page.getByRole('button', { name: /^Account menu for/ }).click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
}

/** The page must fit a phone: nothing may push it wider than the screen. */
async function fitsPhone(page: Page, name: string) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth), name).toBe(false)
  if (process.env.SCREENSHOT_DIR) {
    await page.waitForTimeout(400) // the panel has slid in
    await page.screenshot({ path: `${process.env.SCREENSHOT_DIR}/${name}.png`, fullPage: true })
  }
}

const shortcut = (page: Page, name: string) => page.getByRole('navigation', { name: 'Your pages' }).getByRole('link', { name, exact: true })

async function addPerson(page: Page, person: typeof boss, manager?: string) {
  await page.goto('/')
  await goTo(page, 'Employees')
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('First name').fill(person.first)
  await page.getByLabel('Last name').fill('Tester')
  await page.getByLabel('Date of birth').fill('1990-04-12')
  await page.getByLabel('Gender').selectOption('FEMALE')
  await page.getByLabel('Contact number').fill('+91 98765 43210')
  await page.getByLabel('Work email', { exact: true }).fill(person.email)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `${person.first} Tester` })).toBeVisible()
  await page.getByRole('tab', { name: 'Job' }).click()
  await page.getByRole('button', { name: 'Add job details' }).click()
  await page.getByLabel('Date of joining').fill('2026-01-15')
  await page.getByLabel('Effective from').fill('2026-01-15')
  await page.getByLabel('Job title *').selectOption({ index: 1 })
  await page.getByLabel('Department *').selectOption({ index: 1 })
  await page.getByLabel('Branch *').selectOption({ label: 'Kochi Main Hospital' })
  await page.getByLabel('Employment type *').selectOption({ label: 'Permanent' })
  if (manager) {
    await page.getByLabel('Reporting manager').fill(manager)
    await page.getByRole('option', { name: new RegExp(manager) }).click()
  }
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('main').getByText('Active', { exact: true })).toBeVisible()
  await page.locator('[data-slot="card"]').filter({ has: page.getByRole('heading', { name: 'Shift', exact: true }) }).getByRole('button', { name: 'Change' }).click()
  await page.getByRole('dialog').getByLabel('Shift').selectOption({ label: 'Day shift (09:00–18:00)' })
  await page.getByRole('dialog').getByLabel('Starts on *').fill(written(forgotten))
  await page.getByRole('dialog').getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(/^Day shift · 09:00–18:00$/)).toBeVisible()
  await page.getByRole('tab', { name: 'Access' }).click()
  await page.getByRole('button', { name: 'Invite to sign in' }).click()
  await expect(page.getByText(`Invitation sent to ${person.email}`, { exact: true })).toBeVisible()
}

/** Opens the emailed link, sets a password and signs in. */
async function firstSignIn(page: Page, request: APIRequestContext, person: typeof boss) {
  const found = async () => (await (await request.get(`${mail}/search?query=to:${person.email}`)).json()).messages as { ID: string }[]
  await expect.poll(async () => (await found()).length, { timeout: 15_000 }).toBeGreaterThan(0)
  const texts = await Promise.all((await found()).map(async (m) => (await (await request.get(`${mail}/message/${m.ID}`)).json()).Text as string))
  const link = new URL(texts.find((t) => t.includes('#token='))!.match(/http\S+#token=\S+/)![0])
  await page.goto(`${link.pathname}${link.search}${link.hash}`)
  await page.getByLabel('New password').fill(password)
  await page.getByRole('button', { name: 'Save password' }).click()
  await expect(page.getByRole('status')).toContainText('Password saved')
  await signIn(page, person.email)
}

test.describe.configure({ mode: 'serial' })
test.beforeEach(({ page }) => {
  test.setTimeout(100_000)
  page.setDefaultTimeout(10_000)
})

test('an employee punches, asks for a correction and for leave, all from the shortcuts on Home', async ({ page, request }) => {
  await signIn(page, 'admin@example.test')
  await addPerson(page, boss)
  await addPerson(page, staff, boss.first)
  await signOut(page)
  await firstSignIn(page, request, staff)
  await expect(shortcut(page, 'Punch in and out')).toBeVisible()
  await fitsPhone(page, 'employee-home')

  await shortcut(page, 'Punch in and out').click()
  await page.getByRole('button', { name: 'Punch in' }).click()
  await expect(page.getByText(/^Punched in at /).first()).toBeVisible()
  await fitsPhone(page, 'employee-punch')

  await page.goto('/')
  await shortcut(page, 'My attendance').click()
  await fitsPhone(page, 'employee-attendance')
  await page.getByRole('button', { name: 'Ask for a correction' }).first().click()
  await page.getByLabel('Day', { exact: true }).fill(written(forgotten))
  await expect(page.getByText('No punches on this day.')).toBeVisible()
  for (const [kind, time] of [['IN', '09:00'], ['OUT', '18:00']]) {
    await page.getByRole('button', { name: 'Add a punch' }).click()
    await page.getByLabel('In or out').last().selectOption(kind)
    await page.getByLabel('Time', { exact: true }).last().fill(time)
  }
  await page.getByLabel('Reason').fill(`E2E correction ${stamp}`)
  await fitsPhone(page, 'employee-correction')
  await page.getByRole('button', { name: 'Send for approval' }).click()
  await expect(page.getByText('Request sent.')).toBeVisible()

  await page.goto('/')
  await shortcut(page, 'My leave').click()
  await expect(page.getByRole('region', { name: 'My balances' }).or(page.getByRole('heading', { name: 'My leave' })).first()).toBeVisible()
  await page.getByRole('button', { name: 'Ask for leave' }).click()
  await page.getByLabel('Kind of leave').selectOption({ label: 'Sick leave' })
  await page.getByLabel('First day').fill(written(away))
  await page.getByLabel('How much of the day').selectOption({ label: 'First half' })
  await expect(page.getByText('This takes 0.5 days.')).toBeVisible()
  await page.getByLabel('Reason').fill(`E2E leave ${stamp}`)
  await page.getByRole('button', { name: 'Send for approval' }).click()
  await expect(page.getByText('Your leave request was sent.')).toBeVisible()
  await expect(page.getByText('Waiting', { exact: true })).toBeVisible()
  await fitsPhone(page, 'employee-leave')

  await page.goto('/')
  await shortcut(page, 'Holidays and time').click()
  await expect(page.getByRole('heading', { name: 'My shift' })).toBeVisible()
  await fitsPhone(page, 'employee-holidays')

  // Who else is away is not for employees.
  await page.goto('/')
  await page.getByRole('button', { name: 'Open menu' }).click()
  await expect(page.getByRole('dialog').getByRole('link', { name: 'My leave', exact: true })).toBeVisible()
  await expect(page.getByRole('dialog').getByRole('link', { name: 'Leave', exact: true })).toHaveCount(0)
})

test('a manager who is not HR decides, sees the team calendar and asks for extra work, which the employee answers from Home', async ({ page, request }) => {
  await firstSignIn(page, request, boss)
  const waiting = page.getByTestId('waiting-approvals')
  await expect(waiting.getByRole('link')).toHaveCount(2)
  await fitsPhone(page, 'manager-home')
  for (const [title, reason] of [[/^Attendance request for /, `E2E correction ${stamp}`], [/^Sick leave: /, `E2E leave ${stamp}`]] as const) {
    await page.goto('/')
    await waiting.getByText(title).click()
    await expect(page.getByText(reason)).toBeVisible()
    await fitsPhone(page, `manager-${reason.split(' ')[1]}`)
    await page.getByRole('button', { name: 'Approve', exact: true }).click()
    await expect(page.getByText('Approved', { exact: true }).first()).toBeVisible()
  }

  // The team calendar: the leave with its kind, never the reason, and nobody of another team.
  await page.goto('/')
  await goTo(page, 'Leave')
  await page.getByRole('link', { name: 'Calendar' }).click()
  await expect(page.getByRole('heading', { name: 'Leave calendar' })).toBeVisible()
  if (away.getMonth() !== new Date().getMonth()) await page.getByRole('button', { name: 'Next month' }).click()
  await expect(page.getByRole('main').getByText(`${staff.first} Tester`, { exact: true })).toBeVisible()
  await expect(page.getByRole('main').getByText(/Sick leave/)).toBeVisible()
  await expect(page.getByText(`E2E leave ${stamp}`)).toHaveCount(0)
  await expect(page.getByLabel('Branch')).toHaveCount(0)
  await fitsPhone(page, 'manager-calendar')

  await page.goto('/')
  await goTo(page, 'Extra work')
  await page.getByRole('button', { name: 'Ask for extra work' }).click()
  const form = page.getByRole('dialog')
  await form.getByLabel('Person *').fill(staff.first)
  await form.getByRole('option', { name: new RegExp(staff.first) }).click()
  await form.getByLabel('Day *').fill(written(busy))
  await expect(form.getByLabel('From *')).toHaveValue('18:00')
  await form.getByLabel('To *').fill('20:00')
  await form.getByLabel('Reason *').fill(`E2E month end ${stamp}`)
  await form.getByRole('button', { name: 'Send the request' }).click()
  await expect(page.getByText('The request is sent.')).toBeVisible()
  await signOut(page)

  // The employee finds the line on Home, answers, and the line is gone.
  await signIn(page, staff.email)
  const line = page.getByTestId('my-summary').getByRole('link', { name: /^Extra work is waiting for your answer/ })
  await expect(line).toContainText('Overtime, ')
  await fitsPhone(page, 'employee-home-line')
  await line.click()
  await expect(page.getByRole('dialog').getByText(`E2E month end ${stamp}`).first()).toBeVisible()
  await fitsPhone(page, 'employee-answer')
  await page.getByRole('button', { name: 'Accept', exact: true }).click()
  await expect(page.getByRole('dialog').getByText('Accepted', { exact: true }).first()).toBeVisible()
  await page.goto('/')
  await expect(shortcut(page, 'Punch in and out')).toBeVisible()
  await expect(line).toHaveCount(0)

  // The forgotten day counts now, and the leave waits for the HR manager.
  await shortcut(page, 'My attendance').click()
  if (forgotten.getMonth() !== new Date().getMonth()) await page.getByRole('button', { name: 'Previous month' }).click()
  await page.getByRole('button', { name: 'List', exact: true }).click()
  await expect(page.getByText(/Worked 8h 00m/).first()).toBeVisible()
  await fitsPhone(page, 'employee-attendance-list')
})
