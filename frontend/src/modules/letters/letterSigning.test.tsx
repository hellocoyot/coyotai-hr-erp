import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { LetterSigning } from './LetterSigning'

type Row = { legalEntityId: string; legalEntityName: string; version?: number; signerName?: string; signerTitle?: string; hasSignature: boolean; hasStamp: boolean }
type Body = { version?: number; signerName: string; signerTitle: string }
const server = vi.hoisted(() => ({ row: {} as Row, saved: [] as Body[] }))

// A pretend server with one legal company: every change raises the version, as the real one does.
vi.mock('../../api/client', () => {
  const change = (what: Partial<Row>) => {
    server.row = { ...server.row, ...what, version: (server.row.version ?? -1) + 1 }
    return { response: { ok: true } }
  }
  return {
    api: {
      GET: async () => ({ data: [server.row] }),
      POST: async () => change({ hasSignature: true }),
      DELETE: async () => change({ hasSignature: false }),
      PUT: async (_: string, { body }: { body: Body }) => {
        server.saved.push(body)
        if (body.version !== undefined && body.version !== server.row.version) return { response: { ok: false }, error: { code: 'record.changed' } }
        return change({ signerName: body.signerName, signerTitle: body.signerTitle })
      },
    },
  }
})

let queries: QueryClient
beforeEach(() => {
  server.row = { legalEntityId: 'e1', legalEntityName: 'Alpha Pvt', hasSignature: false, hasStamp: false }
  server.saved = []
  queries = new QueryClient({ defaultOptions: { queries: { retry: false } } })
})
afterEach(cleanup)

const open = async () => {
  render(
    <QueryClientProvider client={queries}>
      <LetterSigning />
    </QueryClientProvider>,
  )
  await screen.findByLabelText("Signer's name")
}
const field = (label: string) => screen.getByLabelText(label) as HTMLInputElement
const type = (label: string, value: string) => fireEvent.change(field(label), { target: { value } })
const addPicture = async () => {
  fireEvent.change(screen.getByLabelText('Signature picture file'), { target: { files: [new File(['x'], 'sign.png', { type: 'image/png' })] } })
  await screen.findByRole('img', { name: 'Signature picture' })
}
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Save' }))

test('what was typed stays when a picture is added or removed, and can then be saved', async () => {
  await open()
  type("Signer's name", 'R. Menon')
  type("Signer's title", 'HR Manager')
  await addPicture()
  expect([field("Signer's name").value, field("Signer's title").value]).toEqual(['R. Menon', 'HR Manager'])
  fireEvent.click(screen.getByRole('button', { name: 'Remove' }))
  await waitFor(() => expect(screen.getAllByText('No picture added.')).toHaveLength(2))
  expect([field("Signer's name").value, field("Signer's title").value]).toEqual(['R. Menon', 'HR Manager'])
  save()
  await waitFor(() => expect(server.row.signerName).toBe('R. Menon'))
  expect(server.saved).toEqual([{ version: 1, signerName: 'R. Menon', signerTitle: 'HR Manager' }])
  expect(screen.queryByRole('alert')).toBeNull()
})

test('the fields follow the saved details while nothing is being typed', async () => {
  server.row = { ...server.row, version: 3, signerName: 'R. Menon' }
  await open()
  expect(field("Signer's name").value).toBe('R. Menon')
  type("Signer's name", '  S. Pillai ')
  save()
  await waitFor(() => expect(field("Signer's name").value).toBe('S. Pillai'))
  server.row = { ...server.row, version: 9, signerName: 'Someone Else' }
  await act(() => queries.invalidateQueries())
  await waitFor(() => expect(field("Signer's name").value).toBe('Someone Else'))
})

test("another person's new signer is not overwritten by what was typed before it", async () => {
  server.row = { ...server.row, version: 3, signerName: 'R. Menon' }
  await open()
  type("Signer's title", 'HR Manager')
  server.row = { ...server.row, version: 4, signerName: 'Someone Else' }
  await addPicture()
  save()
  await screen.findByRole('alert')
  expect(server.row.signerName).toBe('Someone Else')
  expect(field("Signer's title").value).toBe('HR Manager')
})
