import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { ManagerPicker } from './ManagerPicker'
import { PersonSearch } from './PersonSearch'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

Element.prototype.scrollIntoView = () => {} // not in the test browser

const person = (n: number, name: string, status = 'ACTIVE') => ({ id: `e${n}`, name, employeeNumber: `TST-${n}`, designation: 'Nurse', status, signIn: 'NONE' })
const EVERYONE = [person(1, 'Anjali Menon'), person(2, 'Arjun Nambiar'), person(3, 'Ravi Kumar', 'EXITED')]

/** Answers like the server; returns every text that was searched for. */
function serve(permissions = ['employee.view'], team: unknown[] = [], total?: number) {
  const asked: (string | null)[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url)
      if (url.pathname === '/api/v1/companies/mine') return Response.json({ permissions, modules: [], companies: [] })
      if (url.pathname === '/api/v1/employees/team') return Response.json(team)
      if (!permissions.includes('employee.view')) return new Response(null, { status: 403 })
      const q = url.searchParams.get('q')
      asked.push(q)
      const items = EVERYONE.filter((e) => e.name.toLowerCase().includes(q?.toLowerCase() ?? ''))
      return Response.json({ items, total: total ?? items.length })
    }),
  )
  return asked
}

function Filter({ start = { id: '', label: '' }, onSubmit = () => {} }) {
  const [chosen, setChosen] = useState(start)
  return (
    <form onSubmit={(e) => { e.preventDefault(); onSubmit() }}>
      <PersonSearch label="Person" value={chosen.id} valueLabel={chosen.label} emptyLabel="Everyone" onChange={(id, label) => setChosen({ id, label })} />
      <output>{chosen.id}</output>
    </form>
  )
}

const show = async (what: React.ReactNode) => {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{what}</QueryClientProvider>)
  await act(async () => {}) // the permissions arrive
}
const box = () => screen.getByRole('combobox') as HTMLInputElement
const type = (text: string) => fireEvent.change(box(), { target: { value: text } })

test('one box: tap it to see people, type to narrow, tap the person', async () => {
  const asked = serve()
  await show(<Filter />)
  expect(box().placeholder).toBe('Everyone')
  fireEvent.click(box())
  expect(await screen.findAllByRole('option')).toHaveLength(3)
  for (const text of ['a', 'an', 'anj']) type(text)
  await waitFor(() => expect(screen.getAllByRole('option')).toHaveLength(1))
  expect(asked).toEqual([null, 'anj']) // asked once for the word, not for every letter
  fireEvent.click(screen.getByRole('option', { name: /Anjali Menon/ }))
  expect(box().value).toBe('Anjali Menon (TST-1)')
  expect(screen.queryByRole('listbox')).toBeNull()
  expect(document.querySelector('output')!.textContent).toBe('e1')
  fireEvent.click(screen.getByRole('button', { name: 'Clear Person' }))
  expect(box().value).toBe('')
  expect(document.querySelector('output')!.textContent).toBe('')
})

test('the keyboard chooses too, and Enter does not send the form around it', async () => {
  serve()
  const sent = vi.fn()
  await show(<Filter onSubmit={sent} />)
  fireEvent.keyDown(box(), { key: 'ArrowDown' })
  await screen.findAllByRole('option')
  fireEvent.keyDown(box(), { key: 'ArrowDown' })
  fireEvent.keyDown(box(), { key: 'Enter' })
  expect(box().value).toBe('Arjun Nambiar (TST-2)')
  expect(sent).not.toHaveBeenCalled()
})

test('leaving the box without choosing keeps the person who was chosen; emptying it clears them', async () => {
  serve()
  await show(<Filter start={{ id: 'e1', label: 'Anjali Menon (TST-1)' }} />)
  fireEvent.click(box())
  type('rav')
  fireEvent.keyDown(box(), { key: 'Tab' })
  expect(box().value).toBe('Anjali Menon (TST-1)')
  type('')
  expect(document.querySelector('output')!.textContent).toBe('')
})

test('what is typed stays when something else takes the focus, and a tap elsewhere closes the list', async () => {
  serve()
  await show(<><Filter /><button>Menu</button></>)
  fireEvent.click(box())
  type('anj')
  act(() => screen.getByRole('button', { name: 'Menu' }).focus())
  expect(box().value).toBe('anj')
  expect(await screen.findByRole('option', { name: /Anjali Menon/ })).toBeTruthy()
  await new Promise((done) => setTimeout(done)) // the list listens for taps from the next moment on
  fireEvent.pointerDown(document.body)
  fireEvent.click(document.body)
  await waitFor(() => expect(screen.queryByRole('listbox')).toBeNull())
  expect(box().value).toBe('')
})

test('it says when nobody matches, and when there are more people than it shows', async () => {
  serve(['employee.view'], [], 45)
  await show(<Filter />)
  fireEvent.click(box())
  expect(await screen.findByText('Showing the first 20 of 45. Type more letters to find the person.')).toBeTruthy()
  cleanup()
  serve()
  await show(<Filter />)
  fireEvent.click(box())
  type('zzz')
  expect(await screen.findByText('No employee matches your search.')).toBeTruthy()
})

test('a manager without the permission to see employees finds the people of their own team', async () => {
  serve(['attendance.view'], [{ id: 't1', name: 'Divya Pillai' }, { id: 't2', name: 'Kiran Das' }])
  await show(<Filter />)
  fireEvent.click(box())
  expect(await screen.findAllByRole('option')).toHaveLength(2)
  type('das kir')
  fireEvent.click(screen.getByRole('option', { name: /Kiran Das/ }))
  expect(box().value).toBe('Kiran Das')
})

test('a manager cannot be the person themself or someone who has left', async () => {
  serve()
  await show(<ManagerPicker employeeId="e1" value="e9" currentLabel="Meera Thomas" onChange={() => {}} />)
  expect(box().value).toBe('Meera Thomas')
  fireEvent.click(box())
  const options = await screen.findAllByRole('option')
  expect(options.map((o) => o.textContent)).toEqual([expect.stringContaining('Arjun Nambiar')])
})
