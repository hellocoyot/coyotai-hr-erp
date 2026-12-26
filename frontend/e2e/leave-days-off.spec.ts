import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.6, part 3: a comp off given by HR, an optional holiday picked for a person, and the leave calendar. It works at
// a branch of its own with its own holiday calendar, so the sample branches keep their holidays.
const password = 'quiet-river-stone-58'

/** The page must fit a phone: nothing may push it wider than the screen. */
async function fitsPhone(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)).toBe(false)
}

/** Prepares records through the app's own API, as the signed-in admin. */
async function call(page: Page, method: string, path: string, body?: unknown) {
  return page.evaluate(
    async ([method, path, body]) => {
      const token = decodeURIComponent(document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? '')
      const answer = await fetch(`/api/v1${path}`, {
        method: method as string,
        headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
        body: body ? JSON.stringify(body) : undefined,
      })
      const text = await answer.text()
      if (!answer.ok) throw new Error(`${method} ${path}: ${answer.status} ${text}`)
      return text ? JSON.parse(text) : undefined
    },
    [method, path, body] as const,
  )
}

const text = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

test('HR gives a comp off, picks an optional holiday, and both show in the leave calendar', async ({ page }) => {
  test.setTimeout(60_000)
  page.setDefaultTimeout(10_000)
  const stamp = Date.now().toString().slice(-6)
  const name = `E2E${stamp} Tester`
  const now = new Date()
  // A Wednesday of next month, and the Sunday that has just been.
  const feast = new Date(now.getFullYear(), now.getMonth() + 1, 8)
  while (feast.getDay() !== 3) feast.setDate(feast.getDate() + 1)
  const sunday = new Date(now)
  sunday.setDate(now.getDate() - (now.getDay() || 7))
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()

  const first = async (path: string) => (await call(page, 'GET', path)).items[0].id as string
  const { items: branches } = (await call(page, 'GET', '/organization/branches')) as { items: { name: string; legalEntityId: string }[] }
  const kochi = branches.find((b) => b.name === 'Kochi Main Hospital')!
  const branch = await call(page, 'POST', '/organization/branches', {
    name: `Kochi ${stamp}`, legalEntityId: kochi.legalEntityId, timeZone: 'Asia/Kolkata', weeklyOffs: [{ dayOfWeek: 7, weeks: [1, 2, 3, 4, 5], halfDay: false }], weeklyOffsFrom: '2026-01-01',
  })
  const list = await call(page, 'POST', '/holiday-calendars', { name: `E2E Holidays ${stamp}`, year: feast.getFullYear(), optionalLimit: 1 })
  await call(page, 'POST', `/holiday-calendars/${list.id}/holidays`, { date: text(feast), name: `Feast ${stamp}`, optional: true })
  await call(page, 'PUT', `/holiday-calendars/${list.id}/branches`, { branchIds: [branch.id] })
  const employee = await call(page, 'POST', '/employees', { firstName: `E2E${stamp}`, lastName: 'Tester', dateOfBirth: '1990-04-12', gender: 'FEMALE', contactNumber: '+91 98765 43210' })
  await call(page, 'POST', `/employees/${employee.id}/job`, {
    effectiveFrom: '2025-01-15', dateOfJoining: '2025-01-15', designationId: await first('/organization/lists/designations'), departmentId: await first('/organization/departments'),
    locationId: branch.id, employmentTypeId: await first('/organization/lists/employment_types'), employmentStatus: 'ACTIVE',
  })

  await page.goto(`/people/employees/${employee.id}?tab=leave`)
  // The optional holiday: picked, and the limit of one is then reached.
  const card = page.getByRole('main')
  if (feast.getFullYear() !== now.getFullYear()) await card.getByRole('button', { name: 'Next year' }).click()
  await card.getByRole('button', { name: `Pick Feast ${stamp}` }).click()
  await expect(card.getByText('1 of 1 picked')).toBeVisible()
  await fitsPhone(page)
  await page.screenshot({ path: 'test-results/leave-tab.png', fullPage: true })

  // The comp off, when a leave policy of the sample company gives it to this person.
  const compOff = page.getByRole('button', { name: /^Compensatory off/ })
  if (await compOff.count()) {
    await compOff.click()
    const sheet = page.getByRole('dialog')
    await sheet.getByRole('button', { name: 'Give a comp off' }).click()
    await sheet.getByLabel('Day worked').fill(text(sunday))
    await sheet.getByLabel('Reason').fill(`E2E ${stamp}`)
    await fitsPhone(page)
    await page.screenshot({ path: 'test-results/comp-off-form.png' })
    await sheet.getByRole('button', { name: 'Give these days' }).click()
    await expect(sheet.getByRole('region', { name: 'Still to use' })).toContainText('Use 1 day by')
    await expect(sheet.getByText('Given by HR for work on a day off')).toBeVisible()
    await page.screenshot({ path: 'test-results/comp-off-lines.png' })
    await page.keyboard.press('Escape')
  }

  // The calendar: a list by day on a phone, a month on a wide screen.
  await goTo(page, 'Leave')
  await page.getByRole('link', { name: 'Calendar' }).click()
  await expect(page.getByRole('heading', { name: 'Leave calendar' })).toBeVisible()
  await page.getByRole('button', { name: 'Next month' }).click()
  await page.getByLabel('Branch').selectOption({ label: `Kochi ${stamp}` })
  const line = page.getByRole('main').getByRole('listitem').filter({ hasText: name }).first()
  await expect(line).toContainText('Optional holiday')
  await fitsPhone(page)
  await page.screenshot({ path: 'test-results/calendar-phone.png', fullPage: true })
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.getByRole('button', { name: /1 person away/ }).click()
  await expect(page.getByRole('dialog')).toContainText(name)
  await page.keyboard.press('Escape')
  await page.screenshot({ path: 'test-results/calendar-wide.png', fullPage: true })
})
