import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, test, vi } from 'vitest'
import App from './App'
import './i18n'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

type Reply = () => Response

/** Renders the app at a path, with the server's answers replaced. */
function renderApp(path: string, replies: Record<string, Reply> = {}) {
  const all: Record<string, Reply> = {
    '/api/v1/system/info': () => Response.json({ name: 'Jolimate', version: '0.0.1' }),
    '/api/v1/auth/me': () => new Response(null, { status: 401 }),
    ...replies,
  }
  vi.stubGlobal('fetch', vi.fn(async (request: Request) => all[new URL(request.url).pathname]()))
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

test('a signed-out person sees the sign-in screen', async () => {
  renderApp('/')
  expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeDefined()
  expect(await screen.findByText('Jolimate')).toBeDefined()
})

test('a wrong password shows a message', async () => {
  renderApp('/', {
    '/api/v1/auth/login': () => Response.json({ code: 'login.failed' }, { status: 401 }),
  })
  await screen.findByRole('heading', { name: 'Sign in' })
  fill('Email', 'a@example.test')
  fill('Password', 'nope-nope')
  fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
  expect((await screen.findByRole('alert')).textContent).toContain('Incorrect email or password')
})

test('a common password is explained', async () => {
  renderApp('/set-password#token=abc', {
    '/api/v1/auth/password/set': () => Response.json({ code: 'password.common' }, { status: 400 }),
  })
  await screen.findByRole('heading', { name: 'Set your password' })
  fill('New password', 'password123')
  fireEvent.click(screen.getByRole('button', { name: 'Save password' }))
  expect((await screen.findByRole('alert')).textContent).toContain('too common')
})

test('someone in two companies can switch between them', async () => {
  const chosen = vi.fn()
  renderApp('/', {
    '/api/v1/auth/me': () => Response.json({ email: 'a@example.test', fullName: 'A', platformAdmin: false, platformSupport: false }),
    '/api/v1/auth/me/sign-ins': () => Response.json([]),
    '/api/v1/companies/mine': () =>
      Response.json({
        activeId: '1',
        permissions: [],
        companies: [
          { id: '1', name: 'Sample Clinic' },
          { id: '2', name: 'Sample Traders' },
        ],
      }),
    '/api/v1/companies/active': () => {
      chosen()
      return new Response(null, { status: 204 })
    },
  })
  fireEvent.change(await screen.findByLabelText('Company'), { target: { value: '2' } })
  await vi.waitFor(() => expect(chosen).toHaveBeenCalled())
})

test('tells the user when the server cannot be reached', async () => {
  renderApp('/', { '/api/v1/auth/me': () => new Response(null, { status: 500 }) })
  expect((await screen.findByRole('alert')).textContent).toContain('Cannot reach the server')
})
