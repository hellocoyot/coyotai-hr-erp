import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('add an employee with a custom field, ID number and bank account, then find them', async ({ page }) => {
  const stamp = Date.now().toString().slice(-6)
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }
  const save = () => page.getByRole('button', { name: 'Save', exact: true }).click()

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  // A custom field of the company's own.
  await goTo(page, 'Custom fields')
  await page.getByRole('button', { name: 'Add custom field' }).click()
  await page.getByLabel('Field name').fill(`Shirt size ${stamp}`)
  await page.getByLabel('Kind').selectOption('DROPDOWN')
  await page.getByLabel('Choices (one per line)').fill('S\nM\nL')
  await save()
  await expect(page.getByRole('listitem').filter({ hasText: `Shirt size ${stamp}` })).toBeVisible()

  // Add the employee; a missing required value is pointed out first.
  await goTo(page, 'Employees')
  await page.getByRole('button', { name: 'Add employee' }).click()
  await save()
  await expect(page.getByText('This is required.').first()).toBeVisible()
  await page.getByLabel('First name').fill(`E2E${stamp}`)
  await page.getByLabel('Last name').fill('Tester')
  await page.getByLabel('Date of birth').fill('1990-04-12')
  await page.getByLabel('Gender').selectOption('FEMALE')
  await page.getByLabel('Contact number').fill('+91 98765 43210')
  await page.getByLabel('Work email', { exact: true }).fill(`e2e${stamp}@example.test`)
  await page.getByLabel(`Shirt size ${stamp}`).selectOption('M')
  await shot('6-employee-form')
  await save()

  // The profile opens with the automatic number.
  await expect(page.getByRole('heading', { name: `E2E${stamp} Tester` })).toBeVisible()
  await expect(page.getByText(/^[A-Z]*-?\d{3,8}$/)).toBeVisible()
  await expect(page.getByText('12/04/1990').or(page.getByText('12 Apr 1990')).or(page.getByText('04/12/1990')).or(page.getByText('1990-04-12'))).toBeVisible()
  await expect(page.getByText('M', { exact: true })).toBeVisible()

  // ID number: a wrong shape is refused, a right one is saved.
  const pan = page.getByRole('listitem').filter({ hasText: 'PAN (income tax)' })
  await pan.getByRole('button', { name: 'Add' }).click()
  await page.getByLabel('PAN (income tax)').fill('abc123')
  await pan.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByRole('alert')).toContainText('not in the right format')
  await page.getByLabel('PAN (income tax)').fill('abcde 1234-f')
  await pan.getByRole('button', { name: 'Save' }).click()
  await expect(pan.getByText('ABCDE1234F')).toBeVisible()

  // A bank account becomes the salary account.
  await page.getByRole('button', { name: 'Add bank account' }).click()
  await page.getByLabel('Bank name').fill('State Bank')
  await page.getByLabel('Account number', { exact: false }).fill('1234567890')
  await page.getByLabel('IFSC code').fill('SBIN0001234')
  await save()
  const account = page.getByRole('listitem').filter({ hasText: 'State Bank' })
  await expect(account).toContainText('Salary account')
  await expect(account).toContainText('1234567890')
  await shot('7-employee-profile')

  // Change a detail.
  await page.getByRole('button', { name: 'Edit details' }).click()
  await page.getByLabel('Nationality').fill('Indian')
  await save()
  await expect(page.getByText('Indian')).toBeVisible()

  // Find the person in the list by a part of the name.
  await goTo(page, 'Employees')
  await page.getByLabel('Search by name, number or email').fill(`e2e${stamp}`)
  await expect(page.getByRole('link', { name: new RegExp(`E2E${stamp} Tester`) })).toBeVisible()
  await shot('8-employee-list')
})
