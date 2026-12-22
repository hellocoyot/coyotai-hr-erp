import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, test } from 'vitest'
import '../../i18n'
import { OwnRecordNote } from './OwnRecordNote'

afterEach(cleanup)

test('an HR person on their own record is told they cannot change it and who can', () => {
  render(<OwnRecordNote own canEdit={false} holdsEdit />)
  expect(screen.getByRole('note').textContent).toContain('ask another HR person or your Company admin')
})

test('no note on someone else, for a Company admin who may edit, or for a person with no HR permission', () => {
  const { rerender } = render(<OwnRecordNote own={false} canEdit={false} holdsEdit />)
  expect(screen.queryByRole('note')).toBeNull()
  rerender(<OwnRecordNote own canEdit holdsEdit />)
  expect(screen.queryByRole('note')).toBeNull()
  rerender(<OwnRecordNote own canEdit={false} holdsEdit={false} />)
  expect(screen.queryByRole('note')).toBeNull()
})
