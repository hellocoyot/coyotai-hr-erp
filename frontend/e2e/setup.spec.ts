import { expect, test } from '@playwright/test'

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
  await page.getByRole('link', { name: 'Company setup' }).click()

  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Sunrise ${stamp} Pvt Ltd`)
  await page.getByLabel('PAN (income tax)').fill('AAAAA0000A')
  await save()
  await expect(page.getByText(`Sunrise ${stamp} Pvt Ltd`)).toBeVisible()

  await page.getByRole('link', { name: 'Branches' }).click()
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Kochi ${stamp}`)
  await page.getByLabel('Legal company').selectOption({ label: `Sunrise ${stamp} Pvt Ltd` })
  await page.getByLabel('Saturday', { exact: true }).selectOption('half')
  for (const week of [1, 3, 5]) await page.getByLabel(`Week ${week} of Saturday`).uncheck()
  await shot('4-branch-form')
  await save()
  await expect(page.getByText(`Kochi ${stamp}`)).toBeVisible()

  // What was saved comes back when the branch is opened again.
  const row = page.getByRole('listitem').filter({ hasText: `Kochi ${stamp}` })
  await row.getByRole('button', { name: 'Change' }).click()
  await expect(page.getByLabel('Saturday', { exact: true })).toHaveValue('half')
  await expect(page.getByLabel('Week 2 of Saturday')).toBeChecked()
  await expect(page.getByLabel('Week 1 of Saturday')).not.toBeChecked()
  await page.getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('link', { name: 'Departments' }).click()
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Nursing ${stamp}`)
  await save()
  await expect(page.getByText(`Nursing ${stamp}`)).toBeVisible()
  await add()
  await page.getByLabel('Name', { exact: true }).fill(`Nursing ${stamp}`)
  await save()
  await expect(page.getByRole('alert')).toContainText('already used')
  await page.getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('link', { name: 'Employment types' }).click()
  await expect(page.getByText('Permanent')).toBeVisible()
  await shot('5-employment-types')
})
