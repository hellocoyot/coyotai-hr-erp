import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import '../../i18n'
import { HomePage } from './HomePage'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function renderPage(response: Response) {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response))
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <HomePage />
    </QueryClientProvider>,
  )
}

test('shows the product name from the server', async () => {
  renderPage(Response.json({ name: 'Jolimate', version: '0.0.1' }))
  expect(await screen.findByRole('heading', { name: 'Jolimate' })).toBeDefined()
})

test('tells the user when the server cannot be reached', async () => {
  renderPage(new Response(null, { status: 500 }))
  expect(await screen.findByRole('alert')).toBeDefined()
})
