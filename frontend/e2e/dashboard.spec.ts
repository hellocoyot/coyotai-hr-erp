import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
test('HR opens the dashboard and narrows it to one branch', async ({ page }) => {
  test.setTimeout(90_000)
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await goTo(page, 'HR dashboard')
  await expect(page.getByRole('heading', { name: 'HR dashboard' })).toBeVisible()
  const total = page.getByTestId('card-total')
  await expect(total).toContainText('Total employees')
  await expect(page.getByTestId('card-active')).toBeVisible()
  await expect(page.getByTestId('card-birthdays')).toBeVisible()
  await expect(page.getByTestId('card-pendingApprovals')).toBeVisible()
  await expect(page.getByText('Employees by branch')).toBeVisible()

  // Choosing a branch narrows the numbers to it (never above the company total).
  const before = Number((await total.innerText()).match(/\d+/)?.[0])
  await page.getByLabel('Branch').selectOption({ index: 1 })
  await expect(async () => {
    const after = Number((await total.innerText()).match(/\d+/)?.[0])
    expect(after).toBeLessThanOrEqual(before)
  }).toPass()
})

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

/** The page must fit a phone: nothing may push it wider than the screen. */
async function fitsPhone(page: Page, name: string) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth), name).toBe(false)
  if (process.env.SCREENSHOT_DIR) await page.screenshot({ path: `${process.env.SCREENSHOT_DIR}/${name}.png`, fullPage: true })
}

// Step 2.8. It works at a branch of its own where it is about noon, so that a day shift is running at any time of the day.
test('HR sees who is absent, late and on leave today, missing punches and the month so far', async ({ page }) => {
  test.setTimeout(60_000)
  page.setDefaultTimeout(10_000)
  const stamp = Date.now().toString().slice(-6)
  const ahead = 12 - new Date().getUTCHours() // hours before (+) or behind (-) UTC
  const timeZone = `Etc/GMT${ahead > 0 ? '-' : '+'}${Math.abs(ahead)}`
  const date = (days: number) => new Date(Date.now() + ahead * 3_600_000 + days * 86_400_000).toISOString().slice(0, 10)
  const today = date(0)
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()

  const first = async (path: string) => (await call(page, 'GET', path)).items[0].id as string
  const { items: branches } = (await call(page, 'GET', '/organization/branches')) as { items: { name: string; legalEntityId: string }[] }
  const branch = await call(page, 'POST', '/organization/branches', { name: `Kochi ${stamp}`, legalEntityId: branches.find((b) => b.name === 'Kochi Main Hospital')!.legalEntityId, timeZone, weeklyOffs: [] })
  const shift = await call(page, 'POST', '/shifts', {
    name: `E2E Shift ${stamp}`, code: `E${stamp}`, flexible: false, startTime: '09:00', endTime: '18:00', breakMinutes: 60, fullDayMinutes: 480, halfDayMinutes: 240, lateGraceMinutes: 10, earlyGraceMinutes: 10,
  })
  const job = { designationId: await first('/organization/lists/designations'), departmentId: await first('/organization/departments'), employmentTypeId: await first('/organization/lists/employment_types') }
  const names = ['Absent', 'Late', 'Away', 'Forgot']
  const people: string[] = []
  const punch = (employeeId: string, kind: string, day: string, time: string) => call(page, 'POST', '/punches', { employeeId, kind, date: day, time, reason: `E2E ${stamp}` })
  for (const [i, lastName] of names.entries()) {
    const { id } = await call(page, 'POST', '/employees', { firstName: `E2E${stamp}${i}`, lastName, dateOfBirth: '1990-04-12', gender: 'FEMALE', contactNumber: '+91 98765 43210' })
    await call(page, 'POST', `/employees/${id}/job`, { effectiveFrom: date(-1), dateOfJoining: date(-1), locationId: branch.id, employmentStatus: 'ACTIVE', ...job })
    // Yesterday everybody came, and one of them forgot to punch out.
    await punch(id, 'IN', date(-1), '09:00')
    if (lastName !== 'Forgot') await punch(id, 'OUT', date(-1), '18:00')
    // Someone with days already is worked out again at once, today too; for a new person the hourly job does it.
    await call(page, 'PUT', `/employees/${id}/shifts`, { shiftId: shift.id, validFrom: date(-1) })
    people.push(id)
  }
  await punch(people[1], 'IN', today, '09:45')
  await punch(people[3], 'IN', today, '09:00')
  const loss = ((await call(page, 'GET', '/leave-types')) as { id: string; name: string }[]).find((l) => l.name === 'Loss of pay')
  if (loss) await call(page, 'POST', `/employees/${people[2]}/leave/requests`, { leave: { leaveTypeId: loss.id, from: today, to: today, fromPart: 'FULL', toPart: 'FULL', reason: `E2E ${stamp}` }, breakLimits: true })

  await goTo(page, 'HR dashboard')
  await page.getByLabel('Branch').selectOption({ label: `Kochi ${stamp}` })
  const card = (name: string) => page.getByTestId(`card-${name}`)
  await expect(card('late')).toContainText(`E2E${stamp}1 Late`)
  await expect(card('late')).toContainText('Late 0h 45m')
  await expect(card('absent').getByRole('listitem').first()).toContainText(`E2E Shift ${stamp}, from`)
  await expect(card('absent').getByRole('listitem')).toHaveCount(loss ? 1 : 2)
  if (loss) await expect(card('onLeave')).toContainText('Loss of pay')
  await expect(card('missingPunches')).toContainText(`E2E${stamp}3 Forgot`)
  await fitsPhone(page, 'dashboard-phone')
  await page.setViewportSize({ width: 1280, height: 900 })
  await fitsPhone(page, 'dashboard-wide')
  await card('month').getByRole('link', { name: 'Open Attendance' }).click()
  await expect(page.getByRole('heading', { name: 'Attendance', exact: true })).toBeVisible()
})
