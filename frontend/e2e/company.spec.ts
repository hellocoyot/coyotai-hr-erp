import { expect, test } from '@playwright/test'
import { goTo } from './menu'

// Runs after login.spec.ts, which sets the sample admin's password. Puts the settings back when it is done.
const shots = process.env.SCREENSHOT_DIR

test('company settings and the get-started list', async ({ page }) => {
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png`, fullPage: true })
  }

  await page.goto('/')
  await page.getByLabel('Email').fill('admin@example.test')
  await page.getByLabel('Password').fill('quiet-river-stone-58')
  await page.getByRole('button', { name: 'Sign in' }).click()

  // The get-started list is on the home page, and can be hidden and brought back.
  const list = page.getByRole('progressbar', { name: 'Setup progress' })
  await expect(list).toBeVisible()
  await shot('13-checklist')
  await page.getByRole('button', { name: 'Hide' }).click()
  await expect(list).toHaveCount(0)

  await goTo(page, 'Profile and settings')
  await page.getByRole('button', { name: 'Show the get-started list on the home page' }).click()
  await expect(page.getByText('The list is back on the home page')).toBeVisible()

  const prefix = page.getByLabel('Starts with', { exact: false })
  const digits = page.getByLabel('Number of digits')
  const before = { prefix: await prefix.inputValue(), digits: await digits.inputValue() }
  await prefix.fill('tst')
  await digits.selectOption('5')
  await expect(page.getByText('TST-00001')).toBeVisible()
  await shot('14-settings')
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Settings saved')).toBeVisible()
  await page.reload()
  await expect(page.getByLabel('Starts with')).toHaveValue('TST')
  await expect(page.getByLabel('Number of digits')).toHaveValue('5')

  // A logo: upload, see it in the top bar, then take it away again.
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAHnOcQAAAAABJRU5ErkJggg==',
    'base64',
  )
  await page.getByLabel('Logo file').setInputFiles({ name: 'e2e-logo.png', mimeType: 'image/png', buffer: png })
  await expect(page.getByText('Logo saved')).toBeVisible()
  await expect(page.locator('header img[alt="Company logo"]')).toBeVisible()
  await shot('15-logo')
  await page.getByLabel('Logo file').setInputFiles({ name: 'bad.png', mimeType: 'image/png', buffer: Buffer.from('not a picture') })
  await expect(page.getByText('That kind of file is not allowed here')).toBeVisible()
  await page.getByRole('button', { name: 'Remove logo' }).click()
  await expect(page.getByText('Logo removed')).toBeVisible()
  await expect(page.locator('header img[alt="Company logo"]')).toHaveCount(0)

  // Put the sample company's settings back.
  await page.getByLabel('Starts with').fill(before.prefix)
  await page.getByLabel('Number of digits').selectOption(before.digits)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('Settings saved')).toBeVisible()
})
