import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
// Step 1.12: the Access tab on an employee, the Sign-in filter and the bulk invitation.
test('invite an employee from the Access tab, give a role, filter by sign-in, and invite another in bulk', async ({ page }) => {
  test.setTimeout(120_000)
  const stamp = Date.now().toString().slice(-6)
  const shots = process.env.SCREENSHOT_DIR
  const shot = async (name: string) => {
    if (shots) await page.waitForTimeout(700) // let panels finish sliding
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }
  const addEmployee = async (first: string, email: string) => {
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
  }

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  // Added without the invitation tick: there is no sign-in yet.
  const first = `E2E${stamp}`
  const firstEmail = `person${stamp}@example.test`
  await addEmployee(first, firstEmail)
  await page.getByRole('tab', { name: 'Access' }).click()
  await expect(page.getByText(`${first} Tester cannot sign in yet.`)).toBeVisible()
  await expect(page.getByText(`An invitation will go to ${firstEmail}.`)).toBeVisible()
  await shot('26-access-none')
  await page.getByRole('button', { name: 'Invite to sign in' }).click()
  await expect(page.getByText(`Invitation sent to ${firstEmail}`, { exact: true })).toBeVisible()
  await expect(page.getByText(/has not set a password yet/)).toBeVisible()
  await page.getByRole('button', { name: 'Send the invitation again' }).click()
  await expect(page.getByText('Invitation sent again. The earlier link no longer works.')).toBeVisible()

  // Roles are given from the same tab.
  await page.getByRole('button', { name: 'Change roles' }).click()
  await page.getByLabel('HR executive').check()
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByText('Roles saved')).toBeVisible()
  await expect(page.getByText('HR executive', { exact: true })).toBeVisible()
  await shot('27-access-invited')

  // The list shows the state and can be filtered by it.
  await goTo(page, 'Employees')
  await page.getByRole('button', { name: 'Filters' }).click() // on a phone the filters wait behind this
  await page.getByLabel('Sign-in', { exact: true }).selectOption('INVITED')
  await page.getByRole('searchbox').fill(first)
  const row = page.getByRole('listitem').filter({ hasText: `${first} Tester` })
  await expect(row).toContainText('Invited')

  // A second person, invited together with others from the list.
  const second = `E2E${stamp}9`
  await addEmployee(second, `person${stamp}9@example.test`)
  await goTo(page, 'Employees')
  await page.getByRole('searchbox').fill(second)
  await page.getByLabel(`Select ${second} Tester`).check()
  await page.getByRole('button', { name: 'Invite selected (1)' }).click()
  await page.getByRole('button', { name: 'Send invitations' }).click()
  await expect(page.getByText('1 sent, 0 skipped, 0 not sent.')).toBeVisible()
  await expect(page.getByRole('dialog')).toContainText(`${second} Tester`)
  await shot('28-bulk-result')
  await page.getByRole('button', { name: 'Close' }).first().click()
  await expect(page.getByRole('listitem').filter({ hasText: `${second} Tester` })).toContainText('Invited')
})
