import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('set up a legal company, a branch and a department', async ({ page }) => {
  const stamp = Date.now().toString().slice(-6)
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }
  const add = () => page.getByRole('button', { name: 'Add', exact: true }).click()
  const save = () => page.getByRole('button', { name: 'Save' }).click()

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await goTo(page, 'Legal companies')

  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Sunrise ${stamp} Pvt Ltd`)
  await page.getByLabel('PAN (income tax)').fill('AAAAA0000A')
  await save()
  await expect(page.getByRole('listitem').filter({ hasText: `Sunrise ${stamp} Pvt Ltd` })).toBeVisible()

  await goTo(page, 'Branches')
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Kochi ${stamp}`)
  await page.getByLabel('Legal company').selectOption({ label: `Sunrise ${stamp} Pvt Ltd` })
  await page.getByLabel('Saturday', { exact: true }).selectOption('half')
  for (const week of [1, 3, 5]) await page.getByLabel(`Week ${week} of Saturday`).uncheck()
  await shot('4-branch-form')
  await save()
  await expect(page.getByRole('listitem').filter({ hasText: `Kochi ${stamp}` })).toBeVisible()

  // What was saved comes back when the branch is opened again.
  const row = page.getByRole('listitem').filter({ hasText: `Kochi ${stamp}` })
  await row.getByRole('button', { name: 'Change' }).click()
  await expect(page.getByLabel('Saturday', { exact: true })).toHaveValue('half')
  await expect(page.getByLabel('Week 2 of Saturday')).toBeChecked()
  await expect(page.getByLabel('Week 1 of Saturday')).not.toBeChecked()
  await page.getByRole('button', { name: 'Cancel' }).click()

  await goTo(page, 'Departments')
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Nursing ${stamp}`)
  await save()
  const nursing = page.getByRole('listitem').filter({ hasText: `Nursing ${stamp}` })
  await expect(nursing).toBeVisible()
  // The head of the department, for the approval step that goes to the head.
  await nursing.getByRole('button', { name: 'Change' }).click()
  await page.getByLabel('Head of the department').click()
  await page.getByRole('listbox').getByRole('option').first().click()
  await page.waitForTimeout(400)
  await shot('4b-department-head')
  await save()
  await expect(nursing).toContainText('Head: ')
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Nursing ${stamp}`)
  await save()
  await expect(page.getByRole('alert')).toContainText('already used')
  await page.getByRole('button', { name: 'Cancel' }).click()

  await goTo(page, 'Employment types')
  await expect(page.getByText('Permanent')).toBeVisible()
  await shot('5-employment-types')

  // The audit log recorded what was just done, with who did it.
  await goTo(page, 'Audit log')
  const entry = page.getByRole('listitem').filter({ hasText: `Department \u201cNursing ${stamp}\u201d` }).last()
  await expect(entry).toContainText('Added')
  await expect(entry).toContainText('admin@example.test')
  await shot('15-audit-log')
})
