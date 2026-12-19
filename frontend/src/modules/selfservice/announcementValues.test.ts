import { describe, expect, it } from 'vitest'
import { announcementFields, announcementProblem, blankAnnouncement } from './announcementValues'

const TODAY = '2026-12-19'
const filled = { ...blankAnnouncement(), title: 'Holiday', body: 'Office is closed.' }

describe('announcementProblem', () => {
  it('needs a title and a message', () => {
    expect(announcementProblem(blankAnnouncement(), TODAY)).toBe('me.announcements.errors.title')
    expect(announcementProblem({ ...filled, body: ' ' }, TODAY)).toBe('me.announcements.errors.body')
    expect(announcementProblem(filled, TODAY)).toBeNull()
  })
  it('limits the message to 4000 characters', () => {
    expect(announcementProblem({ ...filled, body: 'x'.repeat(4001) }, TODAY)).toBe('me.announcements.errors.body')
  })
  it('needs a target unless it is for everyone', () => {
    expect(announcementProblem({ ...filled, scopeType: 'BRANCH' }, TODAY)).toBe('me.announcements.errors.scope')
    expect(announcementProblem({ ...filled, scopeType: 'BRANCH', scopeId: 'b1' }, TODAY)).toBeNull()
  })
  it('does not accept an end date in the past, but today is fine', () => {
    expect(announcementProblem({ ...filled, expiresOn: '2026-12-18' }, TODAY)).toBe('me.announcements.errors.expires')
    expect(announcementProblem({ ...filled, expiresOn: TODAY }, TODAY)).toBeNull()
  })
})

describe('announcementFields', () => {
  it('leaves out the target of a company-wide one and an empty end date', () => {
    expect(announcementFields({ ...filled, title: ' Holiday ', scopeId: 'ignored' }, true)).toEqual({
      title: 'Holiday',
      body: 'Office is closed.',
      scopeType: 'COMPANY',
      alsoEmail: 'false',
    })
  })
  it('sends the target and end date, and the email tick only when adding', () => {
    const v = { ...filled, scopeType: 'BRANCH' as const, scopeId: 'b1', expiresOn: '2027-01-05', alsoEmail: true }
    expect(announcementFields(v, true)).toMatchObject({ scopeId: 'b1', expiresOn: '2027-01-05', alsoEmail: 'true' })
    expect(announcementFields(v, false)).not.toHaveProperty('alsoEmail')
  })
})
