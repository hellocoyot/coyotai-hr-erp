import { expect, test } from 'vitest'
import { formToOffs, offsToForm } from './weeklyOffs'

test('weekly offs survive a trip through the form', () => {
  const offs = [
    { dayOfWeek: 6, weeks: [2, 4], halfDay: true },
    { dayOfWeek: 7, weeks: [1, 2, 3, 4, 5], halfDay: false },
  ]
  expect(formToOffs(offsToForm(offs))).toEqual(offs)
})

test('a day with no weeks ticked is a working day', () => {
  expect(formToOffs({ off1: 'full', weeks1: '' })).toEqual([])
})
