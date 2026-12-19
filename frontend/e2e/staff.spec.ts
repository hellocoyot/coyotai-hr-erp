import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password.
const shots = process.env.SCREENSHOT_DIR

test('add an employee with a custom field, ID number, bank account, job and pay, then find them', async ({ page }) => {
  test.setTimeout(120_000)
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

  // A job title and a department for the job below (the branch comes from the earlier setup test).
  await goTo(page, 'Job titles')
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Role ${stamp}`)
  await save()
  await expect(page.getByRole('listitem').filter({ hasText: `Role ${stamp}` })).toBeVisible()
  await goTo(page, 'Departments')
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await page.getByLabel('Name', { exact: true }).fill(`Nursing ${stamp}`)
  await save()
  await expect(page.getByRole('listitem').filter({ hasText: `Nursing ${stamp}` })).toBeVisible()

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

  // The profile opens on the Job tab, waiting for the job; the personal details are on the other tab.
  await expect(page.getByRole('heading', { name: `E2E${stamp} Tester` })).toBeVisible()
  await expect(page.getByRole('tab', { name: 'Job', selected: true })).toBeVisible()
  await expect(page.getByText('Add them so the person shows up under a department and branch.')).toBeVisible()
  await page.getByRole('tab', { name: 'Personal' }).click()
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

  // The job: a wrong date is pointed out, then the job is saved, with probation and a worked-out confirmation date.
  await page.getByRole('tab', { name: 'Job' }).click()
  await page.getByRole('button', { name: 'Add job details' }).click()
  await page.getByLabel('Date of joining').fill('2026-01-15')
  await page.getByLabel('Effective from').fill('2026-01-01')
  await save()
  await expect(page.getByText('The change cannot start before the date of joining.').first()).toBeVisible()
  await page.getByLabel('Effective from').fill('2026-01-15')
  await page.getByLabel('Job title *').selectOption({ label: `Role ${stamp}` })
  await page.getByLabel('Department *').selectOption({ label: `Nursing ${stamp}` })
  await page.getByLabel('Branch *').selectOption({ index: 1 })
  await expect(page.getByText(/^Legal company: /)).toBeVisible()
  await page.getByLabel('Employment type *').selectOption({ label: 'Permanent' })
  await page.getByLabel('Probation (months)').fill('6')
  await expect(page.getByText('Worked out from probation: 2026-07-15')).toBeVisible()
  await page.getByRole('button', { name: 'Use it' }).click()
  await shot('9-job-form')
  await save()
  const job = page.getByRole('main')
  await expect(job.getByText(`Role ${stamp}`)).toBeVisible()
  await expect(job.getByText(`Nursing ${stamp}`)).toBeVisible()
  await expect(job.getByText('Active', { exact: true })).toBeVisible()

  // Pay: set, then read back (the admin may see salaries).
  await page.getByRole('button', { name: 'Set pay' }).click()
  await page.getByLabel('Annual cost to company').fill('1200000')
  await page.getByLabel('Effective from').fill('2026-01-15')
  await page.getByLabel('Reason (optional)').fill('Offer letter')
  await save()
  await expect(job.getByText(/1,200,000|12,00,000/).first()).toBeVisible()
  await shot('10-job-tab')

  // History: the timeline shows the joining, the pay and the reason; a filter narrows it.
  await page.getByRole('tab', { name: 'History' }).click()
  await expect(page.getByText(/^Joined as Role /)).toBeVisible()
  await expect(page.getByText('Employee record created')).toBeVisible()
  await expect(page.getByText(/Pay agreed: .*1,?200,?000/)).toBeVisible()
  await expect(page.getByText('Reason: Offer letter')).toBeVisible()
  await page.getByRole('button', { name: 'Salary revisions' }).click()
  await expect(page.getByText(/^Joined as Role /)).toHaveCount(0)
  await expect(page.getByText(/Pay agreed/)).toBeVisible()
  await shot('11-history')

  // Records: add a disciplinary entry, then withdraw it (it stays in the list).
  await page.getByRole('tab', { name: 'Records' }).click()
  await page.getByRole('button', { name: 'Add entry' }).first().click()
  await page.getByLabel('Title *').fill('Written warning')
  await page.getByLabel('Details').fill('Late three times')
  await save()
  await expect(page.getByText('Written warning')).toBeVisible()
  await expect(page.getByText('Late three times')).toBeVisible()
  await page.getByRole('button', { name: 'Withdraw' }).click()
  await expect(page.getByText('(withdrawn)')).toBeVisible()
  await expect(page.getByText('Late three times')).toBeVisible()
  await shot('12-records')

  // Find the person in the list by a part of the name.
  await goTo(page, 'Employees')
  await page.getByLabel('Search by name, number or email').fill(`e2e${stamp}`)
  const found = page.getByRole('link', { name: new RegExp(`E2E${stamp} Tester`) })
  await expect(found).toBeVisible()
  await expect(found).toContainText(`Nursing ${stamp}`)
  // The department filter narrows the list to people in it.
  await page.getByLabel('Search by name, number or email').fill('')
  await page.getByLabel('Department', { exact: true }).selectOption({ label: `Nursing ${stamp}` })
  await expect(page.getByRole('link', { name: new RegExp(`E2E${stamp} Tester`) })).toBeVisible()
  await expect(page.getByRole('listitem')).toHaveCount(1)
  await shot('8-employee-list')

  // Export what is on screen to Excel: the file arrives and is named after the list.
  const download = page.waitForEvent('download')
  await page.getByRole('link', { name: 'Export to Excel' }).click()
  expect((await download).suggestedFilename()).toMatch(/^employees-\d{4}-\d{2}-\d{2}\.xlsx$/)

  // Import from Excel: the template can be downloaded, and a file that is not a spreadsheet is refused.
  await page.getByRole('button', { name: 'Import from Excel' }).click()
  await expect(page.getByRole('heading', { name: 'Import Employees from Excel' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Download template' })).toBeVisible()
  await expect(page.getByText('Date of joining (needed)')).toBeVisible()
  await page.getByLabel('Excel file').setInputFiles({ name: 'bad.xlsx', mimeType: 'application/octet-stream', buffer: Buffer.from('not excel') })
  await expect(page.getByRole('alert')).toContainText('not allowed')
  await shot('23-employee-import')
})
