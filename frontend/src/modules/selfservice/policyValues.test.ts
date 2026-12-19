import { describe, expect, it } from 'vitest'
import { blankPolicy, policyFields, policyProblem } from './policyValues'

describe('policyProblem', () => {
  it('needs a title', () => {
    expect(policyProblem(blankPolicy())).toBe('me.policies.errors.title')
    expect(policyProblem({ ...blankPolicy(), title: 'Leave policy' })).toBeNull()
  })
  it('needs a target unless the policy is for everyone', () => {
    expect(policyProblem({ ...blankPolicy(), title: 'Parking', scopeType: 'BRANCH' })).toBe('me.policies.errors.scope')
    expect(policyProblem({ ...blankPolicy(), title: 'Parking', scopeType: 'BRANCH', scopeId: 'b1' })).toBeNull()
  })
  it('limits the note to 500 characters', () => {
    expect(policyProblem({ ...blankPolicy(), title: 'X', note: 'n'.repeat(501) })).toBe('me.policies.errors.note')
  })
})

describe('policyFields', () => {
  it('leaves out an empty note and the target of a company-wide policy', () => {
    expect(policyFields({ title: ' Dress code ', note: ' ', scopeType: 'COMPANY', scopeId: 'ignored' })).toEqual({ title: 'Dress code', scopeType: 'COMPANY' })
  })
  it('sends the target of a branch policy', () => {
    expect(policyFields({ title: 'Parking', note: 'Level 2', scopeType: 'BRANCH', scopeId: 'b1' })).toEqual({ title: 'Parking', note: 'Level 2', scopeType: 'BRANCH', scopeId: 'b1' })
  })
})
