import { createInstance } from 'i18next'
import { expect, test } from 'vitest'
import en from '../../i18n/en.json'
import { resolveText } from './who'

const i18n = createInstance()
await i18n.init({ lng: 'en', resources: { en: { translation: en } }, interpolation: { escapeValue: false } })
const t = i18n.t.bind(i18n)

test('a step sent on because no one else holds a ready-made role names that role', () => {
  expect(resolveText(t, 'role.empty:b:HR_MANAGER')).toBe('no one else holds the HR manager role')
})

test("a step sent on because no one else holds the company's own role names it, even with a colon in the name", () => {
  expect(resolveText(t, 'role.empty:c:Ward lead: nights')).toBe('no one else holds the Ward lead: nights role')
})

test('older notes without a role name, and the other reasons, still read well', () => {
  expect(resolveText(t, 'role.empty')).toBe('no one else holds that role')
  expect(resolveText(t, 'manager.missing')).toBe('no reporting manager found')
})

test('a step whose role is held only for other parts of the company says so', () => {
  expect(resolveText(t, 'role.elsewhere:b:HR_MANAGER')).toBe("no one with the HR manager role covers this person's branch or department")
  expect(resolveText(t, 'head.self')).toBe('the person is the department head')
})
