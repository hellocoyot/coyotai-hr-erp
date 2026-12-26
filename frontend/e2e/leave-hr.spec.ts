import { expect, test, type Page } from '@playwright/test'
import { goTo } from './menu'

// Needs the sample admin's password, which login.spec.ts sets (run it first on a new database).
// Step 2.6, part 2: HR sets an opening balance for a new employee, corrects it, enters leave past a limit of the
// policy and takes it back. Needs a leave policy with sick leave that covers the Kochi branch.
const password = 'quiet-river-stone-58'

/** The page must fit a phone: nothing may push it wider than the screen. */
async function fitsPhone(page: Page) {
  const wider = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
  expect(wider).toBe(false)
}

/** A day of last week that is not a Sunday. */
function lastWeek(): string {
  const d = new Date(Date.now() - 6 * 24 * 3600 * 1000)
  if (d.getDay() === 0) d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

test('HR sets and corrects a balance, enters leave and takes it back', async ({ page }) => {
  test.setTimeout(60_000)
  page.setDefaultTimeout(10_000)
  const stamp = Date.now().toString().slice(-6)
  const first = `E2E${stamp}`
  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()
  await goTo(page, 'Employees')
  await page.getByRole('button', { name: 'Add employee' }).click()
  await page.getByLabel('First name').fill(first)
  await page.getByLabel('Last name').fill('Tester')
  await page.getByLabel('Date of birth').fill('1990-04-12')
  await page.getByLabel('Gender').selectOption('FEMALE')
  await page.getByLabel('Contact number').fill('+91 98765 43210')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('heading', { name: `${first} Tester` })).toBeVisible()
  await page.getByRole('tab', { name: 'Job' }).click()
  await page.getByRole('button', { name: 'Add job details' }).click()
  await page.getByLabel('Date of joining').fill('2025-01-15')
  await page.getByLabel('Effective from').fill('2025-01-15')
  await page.getByLabel('Job title *').selectOption({ index: 1 })
  await page.getByLabel('Department *').selectOption({ index: 1 })
  await page.getByLabel('Branch *').selectOption({ label: 'Kochi Main Hospital' })
  await page.getByLabel('Employment type *').selectOption({ label: 'Permanent' })
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('main').getByText('Active', { exact: true })).toBeVisible()

  // The balance: what was left on a day, then a correction. Both show as lines.
  await page.getByRole('tab', { name: 'Leave' }).click()
  await page.getByRole('button', { name: /^Sick leave/ }).click()
  const sheet = page.getByRole('dialog')
  await sheet.getByRole('button', { name: 'Opening balance' }).click()
  await sheet.getByLabel('At the end of').fill(lastWeek())
  await sheet.getByLabel('Days left').fill('4.5')
  await sheet.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('The opening balance was saved.')).toBeVisible()
  await sheet.getByRole('button', { name: 'Correct the balance' }).click()
  await sheet.getByLabel('Days', { exact: true }).fill('1')
  await sheet.getByLabel('Reason').fill(`E2E ${stamp}`)
  await sheet.getByRole('button', { name: 'Save' }).click()
  await expect(sheet.getByText('Corrected by HR')).toBeVisible()
  // The form may still be closing with the same words in it, so look at the lines only.
  await expect(sheet.getByRole('listitem').filter({ hasText: `E2E ${stamp}` })).toBeVisible()
  await fitsPhone(page)
  await page.keyboard.press('Escape')
  await expect(page.getByRole('button', { name: /Sick leave.*5\.5 left/ })).toBeVisible()

  // Leave on the day of the opening balance would count twice; today is fine.
  await page.getByRole('button', { name: 'Enter leave' }).click()
  await sheet.getByLabel('Kind of leave').selectOption({ label: 'Sick leave' })
  await sheet.getByLabel('First day').fill(lastWeek())
  await expect(sheet.getByText(/is already part of the opening balance/)).toBeVisible()
  const loss = await sheet.getByLabel('Kind of leave').locator('option', { hasText: 'Loss of pay' }).count()
  if (loss) {
    await sheet.getByLabel('Kind of leave').selectOption({ label: 'Loss of pay' })
    await expect(sheet.getByText('These days are not paid.')).toBeVisible()
    await sheet.getByLabel('Reason').fill(`E2E leave ${stamp}`)
    await fitsPhone(page)
    await sheet.getByRole('button', { name: 'Enter this leave' }).click()
    await expect(page.getByText('The leave was entered and is approved.')).toBeVisible()

    // It is in the list of everyone's leave, and HR takes it back there.
    await goTo(page, 'Leave')
    await expect(page.getByRole('heading', { name: 'Leave', exact: true })).toBeVisible()
    await fitsPhone(page)
    // The year end of everyone: a preview in the last 30 days of the leave year, else the last result.
    await page.getByRole('button', { name: 'Year end' }).click()
    await expect(sheet.getByRole('link').first()).toBeVisible()
    await fitsPhone(page)
    await page.keyboard.press('Escape')
    await page.getByRole('button', { name: `${first} Tester` }).click()
    await expect(sheet.getByText('Entered by HR')).toBeVisible()
    await sheet.getByRole('button', { name: 'Cancel leave' }).click()
    await sheet.getByLabel('Why?').fill('Entered by mistake')
    await sheet.getByRole('button', { name: 'Cancel these days' }).click()
    await expect(page.getByText('The days were cancelled.')).toBeVisible()
  }
})
