import { describe, expect, it } from 'vitest'
import { initials } from './initials'

describe('initials', () => {
  it('uses first and last name', () => expect(initials('Meera Nair Kumar')).toBe('MK'))
  it('uses two letters of a single name', () => expect(initials('platform')).toBe('PL'))
  it('copes with extra spaces and an empty name', () => {
    expect(initials('  asha   rao ')).toBe('AR')
    expect(initials('   ')).toBe('?')
  })
})
