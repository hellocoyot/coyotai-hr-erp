import type { Page } from '@playwright/test'

// Screens that now sit on the Setup page instead of in the side menu.
const setupScreens = ['Profile and settings', 'Legal companies', 'Branches', 'Departments', 'Job titles', 'Grades', 'Categories', 'Employment types', 'Custom fields', 'Users and access', 'Roles', 'Audit log', 'Document types', 'Policies', 'Announcements', 'Letter templates', 'Letter signing', 'Approval chains', 'Notification messages', 'Shifts', 'Holidays', 'Punching rules', 'Attendance rules', 'Leave types', 'Leave policies']

/** Opens a screen from the menu (behind a button on a phone). Setup screens are reached through the Setup page. */
export async function goTo(page: Page, name: string) {
  await page.getByRole('button', { name: 'Open menu' }).click()
  const menu = page.getByRole('dialog')
  if (setupScreens.includes(name)) {
    await menu.getByRole('link', { name: 'Setup', exact: true }).click()
    await page.getByRole('link', { name, exact: true }).click()
  } else {
    await menu.getByRole('link', { name, exact: true }).click()
  }
}
