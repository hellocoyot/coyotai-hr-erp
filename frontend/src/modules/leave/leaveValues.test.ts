import { expect, test } from 'vitest'
import i18n from '../../i18n'
import { blankRule, changedValue, describeRule, fromRule, type LeaveRule, ruleBody, ruleProblem, type RuleValues } from './leaveValues'

const t = i18n.t.bind(i18n)
const earned: LeaveRule = {
  credit: 'MONTHLY', days: 18, usable: 'AFTER_MONTHS', usableMonths: 6, minDays: 0.5, halfDays: true, noticeDays: 7, lateDays: 0,
  offsCount: false, belowZeroDays: 0, carryDays: 30, encashRest: true, encashOnExit: true,
}

test('a rule goes through the form unchanged', () => {
  expect(JSON.parse(JSON.stringify(ruleBody(fromRule(earned))))).toEqual(earned)
  const sick: LeaveRule = { ...earned, credit: 'YEARLY', usable: 'FIRST_DAY', usableMonths: undefined, noticeDays: 0, lateDays: 7, documentAfterDays: 0, carryDays: 5, carryMonths: 3, encashLimit: 10, gender: 'FEMALE', maxDays: 3 }
  expect(JSON.parse(JSON.stringify(ruleBody(fromRule(sick))))).toEqual(JSON.parse(JSON.stringify(sick)))
})

test('values that do not apply to the chosen kind are not sent', () => {
  const body = ruleBody({ ...fromRule(earned), credit: 'PER_CASE', usable: 'FIRST_DAY', asking: 'ANY' })
  expect(body).toMatchObject({ days: 18, carryDays: 0, encashRest: false, encashOnExit: false, noticeDays: 0 })
  expect(body.usableMonths).toBeUndefined()
  const compOff = ruleBody(blankRule('COMP_OFF'))
  expect(compOff.credit).toBe('WORKED')
  expect(compOff.compOffValidDays).toBe(60)
  expect(compOff.days).toBeUndefined()
})

test.each<[string, Partial<RuleValues>, string | null]>([
  ['fine', {}, null],
  ['a comma works', { days: '7,5' }, null],
  ['no days', { days: '' }, 'error.leave-rule.days'],
  ['not a half', { days: '7.3' }, 'error.leave-rule.days'],
  ['no months', { usableMonths: '' }, 'error.leave-rule.months'],
  ['half a day without half days', { halfDays: false }, 'error.leave-rule.request-days'],
  ['largest below smallest', { minDays: '3', maxDays: '2' }, 'error.leave-rule.request-days'],
  ['no notice days', { noticeDays: '0' }, 'error.leave-rule.notice'],
  ['document days', { documentAfterDays: '1.5' }, 'error.leave-rule.document'],
  ['carry months', { carryMonths: '13' }, 'error.leave-rule.year-end'],
  ['carry months are ignored when nothing is carried', { carryDays: '0', carryMonths: '13' }, null],
])('checks the typed rule: %s', (_, over, problem) => {
  expect(ruleProblem({ ...fromRule(earned), ...over })).toBe(problem)
})

test('a rule reads as short sentences, with "1 day" and "2 days"', () => {
  expect(describeRule(t, earned)).toEqual([
    '18 days a year, given every month',
    'Can be used after 6 months',
    'Asked for at least 7 days before',
    'Up to 30 days carried forward',
    'Days above that are paid out at the year end',
    'Paid out when the person leaves',
  ])
  expect(describeRule(t, { ...earned, credit: 'PER_CASE', days: 1, usable: 'FIRST_DAY', noticeDays: 0 })).toEqual(['1 day for each case, given by HR'])
  expect(describeRule(t, ruleBody(blankRule('COMP_OFF')))[0]).toBe('Earned by working on a day off; lapses after 60 days')
})

test('history values are in words', () => {
  expect(changedValue(t, 'credit', 'MONTHLY')).toBe('Every month')
  expect(changedValue(t, 'encashRest', 'true')).toBe('yes')
  expect(changedValue(t, 'maxDays', undefined)).toBe('none')
  expect(changedValue(t, 'branches', undefined)).toBe('all')
  expect(changedValue(t, 'days', '12')).toBe('12')
})
