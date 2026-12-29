import { execFileSync } from 'node:child_process'
import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.6c: HR asks a new employee for overtime, the employee accepts, the punches are compared with the plan, and the
// Company admin (nobody is their manager) confirms the hours.
const password = 'quiet-river-stone-58'
const mail = 'http://localhost:8025/api/v1'
const now = process.env.E2E_NOW ? new Date(process.env.E2E_NOW) : new Date() // for a server whose clock runs ahead
const DAY = 24 * 3600 * 1000

/** The nearest Monday to Friday before (-1) or after (1) today, written 2026-12-31. */
function workday(step: 1 | -1): string {
  let d = new Date(now.getTime() + step * DAY)
  while (d.getDay() === 0 || d.getDay() === 6) d = new Date(d.getTime() + step * DAY)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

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
async function fitsPhone(page: Page) {
  const wider = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
  expect(wider).toBe(false)
}

/** Extra work can only be asked for in the future, so the test moves its own agreed request to a day that is over. */
function letTheDayPass(employee: string, from: string, to: string) {
  const sql = `update extra_shifts x set work_date = x.work_date - (date '${from}' - date '${to}'), starts_at = x.starts_at - (date '${from}' - date '${to}') * interval '1 day',
    ends_at = x.ends_at - (date '${from}' - date '${to}') * interval '1 day' from employees e where e.id = x.employee_id and e.first_name = '${employee}'`
  const out = execFileSync('docker', ['compose', 'exec', '-T', 'postgres', 'psql', '-U', 'postgres', '-d', process.env.E2E_DB ?? 'hr', '-v', 'ON_ERROR_STOP=1', '-c', sql], { encoding: 'utf8' })
  expect(out.trim()).toBe('UPDATE 1')
}

test('overtime is asked for, accepted, worked and confirmed', async ({ page, request }) => {
  test.setTimeout(120_000)
  page.setDefaultTimeout(10_000)
  const over = workday(-1)
  const coming = workday(1)
  test.skip(over < '2026-12-30', 'Overtime is asked for from 30 December 2026 on')
  if (process.env.E2E_NOW) await page.clock.install({ time: now })
  const shot = async (name: string) => {
    if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.SCREENSHOT_DIR}/${name}.png` })
  }
  const stamp = Date.now().toString().slice(-6)
  const first = `E2E${stamp}`
  const email = `person${stamp}@example.test`
  await signIn(page, 'admin@example.test')
  // A new employee on the day shift, invited to sign in.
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
  await page.locator('[data-slot="card"]').filter({ has: page.getByRole('heading', { name: 'Shift', exact: true }) }).getByRole('button', { name: 'Change' }).click()
  await page.getByRole('dialog').getByLabel('Shift').selectOption({ label: 'Day shift (09:00–18:00)' })
  await page.getByRole('dialog').getByLabel('Starts on *').fill(over)
  await page.getByRole('dialog').getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText(/^Day shift · 09:00–18:00$/)).toBeVisible()
  await page.getByRole('tab', { name: 'Access' }).click()
  await page.getByRole('button', { name: 'Invite to sign in' }).click()
  await expect(page.getByText(`Invitation sent to ${email}`, { exact: true })).toBeVisible()

  // HR asks for two hours of overtime. The day, the kind and the start are filled in from the person's shift.
  await page.goto('/')
  await goTo(page, 'Extra work')
  await page.getByRole('button', { name: 'Ask for extra work' }).click()
  const form = page.getByRole('dialog')
  await form.getByLabel('Person *').fill(first)
  await form.getByRole('option', { name: new RegExp(`${first} Tester`) }).click()
  await form.getByLabel('Day *').fill(coming)
  await expect(form.getByText(/^Working day\. Shift: Day shift/)).toBeVisible()
  await expect(form.getByLabel('From *')).toHaveValue('18:00')
  await form.getByLabel('To *').fill('20:00')
  await form.getByLabel('Reason *').fill(`E2E month end ${stamp}`)
  await expect(form.getByRole('status')).toContainText(/(18:00 to 20:00|6:00 PM to 8:00 PM)/)
  await fitsPhone(page)
  await shot('ask')
  await form.getByRole('button', { name: 'Send the request' }).click()
  await expect(page.getByText('The request is sent.')).toBeVisible()
  await expect(page.getByRole('button', { name: `${first} Tester` })).toBeVisible()
  await fitsPhone(page)
  await shot('list')
  await signOut(page)

  // The employee opens the emailed link, sets a password, signs in and accepts.
  await expect.poll(async () => (await (await request.get(`${mail}/search?query=to:${email}`)).json()).messages.length as number, { timeout: 15_000 }).toBeGreaterThan(0)
  const messages = (await (await request.get(`${mail}/search?query=to:${email}`)).json()).messages as { ID: string }[]
  const texts = await Promise.all(messages.map(async (m) => (await (await request.get(`${mail}/message/${m.ID}`)).json()).Text as string))
  const link = new URL(texts.find((t) => t.includes('#token='))!.match(/http\S+#token=\S+/)![0])
  await page.goto(`${link.pathname}${link.search}${link.hash}`)
  await page.getByLabel('New password').fill(password)
  await page.getByRole('button', { name: 'Save password' }).click()
  await expect(page.getByRole('status')).toContainText('Password saved')
  await signIn(page, email)
  await goTo(page, 'My extra work')
  await expect(page.getByText('Waiting for an answer')).toBeVisible()
  await page.getByRole('button', { name: 'Overtime' }).click()
  await expect(page.getByText(`E2E month end ${stamp}`).first()).toBeVisible()
  await fitsPhone(page)
  await shot('answer')
  await page.getByRole('button', { name: 'Accept', exact: true }).click()
  await expect(page.getByRole('dialog').getByText('Accepted', { exact: true }).first()).toBeVisible()
  await expect(page.getByRole('dialog').getByRole('button', { name: 'Accept', exact: true })).toHaveCount(0)
  await signOut(page)

  // The day is over, and the punches are there: in on time, out half an hour after the planned end.
  letTheDayPass(first, coming, over)
  await signIn(page, 'admin@example.test')
  await goTo(page, 'Punches')
  for (const [kind, time] of [[/^(Punch in|In)$/, '09:00'], [/^(Punch out|Out)$/, '20:30']] as const) {
    await page.getByRole('button', { name: 'Add a punch' }).click()
    const sheet = page.getByRole('dialog')
    await sheet.getByLabel('Person *').fill(first)
    await sheet.getByRole('option', { name: new RegExp(`${first} Tester`) }).click()
    await sheet.getByRole('radio', { name: kind }).check()
    await sheet.getByLabel('Day *').fill(over)
    await sheet.getByLabel('Time *').fill(time)
    await sheet.getByLabel('Reason *').fill(`E2E punch ${stamp}`)
    await sheet.getByRole('button', { name: 'Add a punch' }).click()
    await expect(sheet).toHaveCount(0)
  }

  // The hours wait to be confirmed: only the two planned ones count.
  await page.goto('/approvals')
  await page.getByText(/^Overtime on .*: 2h 00m$/).first().click()
  await expect(page.getByText(`${first} Tester`).first()).toBeVisible()
  await fitsPhone(page)
  await shot('confirm')
  await page.getByRole('button', { name: 'Approve', exact: true }).click()
  await expect(page.getByText('Approved', { exact: true }).first()).toBeVisible()
  await page.goto('/people/extra-work')
  await page.getByRole('button', { name: `${first} Tester` }).click()
  const opened = page.getByRole('dialog')
  await expect(opened.getByText('Confirmed', { exact: true })).toBeVisible()
  await expect(opened.getByText('2h 00m overtime')).toBeVisible()
  await expect(opened.getByText('2h 30m')).toBeVisible() // the real hours stay visible
  await fitsPhone(page)
  await shot('result')

  // The new rules fit a phone too.
  await page.goto('/setup/attendance-rules')
  await expect(page.getByLabel('Work on a weekly off earns')).toBeVisible()
  await fitsPhone(page)
  await signOut(page)
})
