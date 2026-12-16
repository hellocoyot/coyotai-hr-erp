import type { Page } from '@playwright/test'

/** Opens a screen from the menu, which is behind a button on a phone. */
export async function goTo(page: Page, name: string) {
  await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('dialog').getByRole('link', { name, exact: true }).click()
}
