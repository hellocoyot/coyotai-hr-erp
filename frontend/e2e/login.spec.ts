import { expect, test } from '@playwright/test'

// Local development only: this changes the password of the sample admin.
// The app sends one link per 2 minutes, so wait that long between runs.
const email = 'admin@example.test'
const password = 'quiet-river-stone-58'
const mail = 'http://localhost:8025/api/v1'
const shots = process.env.SCREENSHOT_DIR

test('set a password from the emailed link, sign in, sign out', async ({ page, request }) => {
  const shot = async (name: string) => {
    if (shots) await page.screenshot({ path: `${shots}/${name}.png` })
  }
  const newest = async () => {
    const found = await (await request.get(`${mail}/search?query=to:${email}`)).json()
    return found.messages[0]?.ID as string | undefined
  }
  const before = await newest()

  await page.goto('/forgot-password')
  await page.getByLabel('Email').fill(email)
  await page.getByRole('button', { name: 'Email me a link' }).click()
  await expect(page.getByRole('status')).toBeVisible()
  await expect.poll(newest, { timeout: 10_000 }).not.toBe(before)
  const message = await (await request.get(`${mail}/message/${await newest()}`)).json()
  const link = message.Text.match(/http\S+#token=\S+/)[0]

  await page.goto(link)
  await page.getByLabel('New password').fill('password123')
  await page.getByRole('button', { name: 'Save password' }).click()
  await expect(page.getByRole('alert')).toContainText('too common')
  await shot('1-set-password')
  await page.getByLabel('New password').fill(password)
  await page.getByRole('button', { name: 'Save password' }).click()

  await expect(page.getByRole('status')).toContainText('Password saved')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill('not-the-password')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('alert')).toContainText('Incorrect email or password')
  await shot('2-sign-in')
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()

  await expect(page.getByRole('heading', { name: /Welcome/ })).toBeVisible()
  await page.reload() // still signed in after a reload
  await expect(page.getByText('Recent sign-ins')).toBeVisible()
  const company = page.getByLabel('Company')
  await company.selectOption({ label: 'Sample Traders' })
  await page.reload()
  await expect(company.locator('option:checked')).toHaveText('Sample Traders')
  await company.selectOption({ label: 'Sample Clinic' })
  await expect(company.locator('option:checked')).toHaveText('Sample Clinic')
  await shot('3-home')
  const cookies = await page.context().cookies()
  expect(cookies.find((c) => c.name === 'SESSION')?.httpOnly).toBe(true)
  await page.getByRole('button', { name: /^Account menu for/ }).click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
})
