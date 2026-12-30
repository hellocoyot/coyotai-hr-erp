import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
// Step 2.2: a branch asks for GPS, a new employee punches in and out from a phone (the phone's location is faked),
// and HR sees the punches, adds one with a reason and cancels one.
const password = 'quiet-river-stone-58'
const mail = 'http://localhost:8025/api/v1'
const kochi = { latitude: 9.9312, longitude: 76.2673, accuracy: 10 }
const faraway = { latitude: 10.5276, longitude: 76.2144, accuracy: 10 } // about 70 km away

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

async function setGps(page: Page, on: boolean) {
  await goTo(page, 'Punching rules')
  const card = page.locator('[data-slot="card"]').filter({ hasText: 'Kochi Main Hospital' }).first()
  const box = card.getByRole('checkbox', { name: /Check the location when punching/ })
  await expect(card).toBeVisible()
  if ((await box.isChecked()) !== on) {
    await box.setChecked(on)
    await card.getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page.getByText('Saved', { exact: true }).first()).toBeVisible()
  }
  await fitsPhone(page)
}

test('a branch asks for GPS, an employee punches in and out, and HR adds and cancels a punch', async ({ page, request, context }) => {
  test.setTimeout(240_000)
  const stamp = Date.now().toString().slice(-6)
  const first = `E2E${stamp}`
  const email = `person${stamp}@example.test`
  await context.grantPermissions(['geolocation'])

  // HR switches the location check on for the branch.
  await signIn(page, 'admin@example.test')
  await goTo(page, 'Punching rules')
  await expect(page.getByRole('heading', { name: 'Kochi Main Hospital' })).toBeVisible()
  await setGps(page, true)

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
  // A day shift, whatever the branch has: on a night shift a morning punch belongs to the day before.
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

  // Punching from far away is refused; from the branch it is saved, then out.
  await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('dialog').getByRole('link', { name: 'Punch in and out', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Punch in and out' })).toBeVisible()
  await expect(page.getByText(/within 100 m of the branch/)).toBeVisible()
  await expect(page.getByLabel('Time now')).toHaveText(/^\d{1,2}:\d\d:\d\d( [AP]M)?$/)
  await context.setGeolocation(faraway)
  await page.getByRole('button', { name: 'Punch in' }).click()
  await expect(page.getByRole('alert').filter({ hasText: 'too far from the branch' })).toBeVisible()
  await expect(page.getByText('No punches yet.')).toBeVisible()
  await context.setGeolocation(kochi)
  await page.getByRole('button', { name: 'Punch in' }).click()
  await expect(page.getByText(/^Punched in at /).first()).toBeVisible()
  await expect(page.getByRole('listitem').filter({ hasText: /Phone|Computer/ })).toHaveCount(1)
  await page.getByRole('button', { name: 'Punch in' }).click() // a repeat is kept, with a warning
  await expect(page.getByText(/You already punched in at/)).toBeVisible()
  await page.getByRole('button', { name: 'Punch out' }).click()
  await expect(page.getByRole('listitem').filter({ hasText: /Phone|Computer/ })).toHaveCount(3)
  await fitsPhone(page)
  await signOut(page)

  // HR sees the punches, adds one with a reason and cancels it.
  await signIn(page, 'admin@example.test')
  await goTo(page, 'Punches')
  await page.getByLabel('Person', { exact: true }).fill(first)
  await page.getByRole('option', { name: new RegExp(`${first} Tester`) }).click()
  await expect(page.getByLabel('Person', { exact: true })).toHaveValue(new RegExp(`^${first} Tester \\(.+\\)$`))
  await expect(page.getByText('3 punches')).toBeVisible()
  // The file holds the same three punches, and nobody else's.
  const file = await page.getByRole('link', { name: 'Export to Excel' }).getAttribute('href')
  expect((await page.request.get(file!)).status()).toBe(200)
  const lines = (await (await page.request.get(file!.replace('format=xlsx', 'format=csv'))).text()).trim().split('\n').slice(1)
  expect(lines).toHaveLength(3)
  expect(lines.every((line) => line.includes(`${first} Tester`))).toBe(true)
  await fitsPhone(page)
  await page.getByLabel('From day').fill(yesterday())
  await page.getByLabel('Up to day').fill(yesterday())
  await expect(page.getByText('No punches for these days.')).toBeVisible()
  await page.getByRole('button', { name: 'Add a punch' }).click()
  await page.getByRole('button', { name: 'Add a punch' }).last().click()
  await expect(page.getByText('Choose the person.')).toBeVisible()
  await page.getByRole('dialog').getByLabel('Person *').fill(first)
  await page.getByRole('dialog').getByRole('option', { name: new RegExp(`${first} Tester`) }).click()
  await page.getByRole('dialog').getByLabel('Time *').fill('09:00')
  await page.getByRole('dialog').getByLabel('Reason *').fill(`E2E punch ${stamp}`)
  await page.getByRole('dialog').getByRole('button', { name: 'Add a punch' }).click()
  await expect(page.getByText(`Reason: E2E punch ${stamp}`)).toBeVisible()
  await expect(page.getByText(/Added by HR · Kochi Main Hospital/)).toBeVisible()
  await page.getByRole('button', { name: 'Cancel punch' }).click()
  await page.getByRole('dialog').getByLabel('Reason *').fill('E2E cancelled')
  await page.getByRole('button', { name: 'Cancel this punch' }).click()
  await expect(page.getByText('Cancelled because: E2E cancelled')).toBeVisible()
  await expect(page.getByText('Cancelled', { exact: true })).toBeVisible()
  await fitsPhone(page)

  // The branch goes back to asking for no location.
  await setGps(page, false)
})

function yesterday(): string {
  const d = new Date(Date.now() - 24 * 3600 * 1000)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
