import createClient from 'openapi-fetch'
import type { paths } from './schema'

/** Typed client. Regenerate the types with `npm run api:generate`. */
export const api = createClient<paths>({
  baseUrl: window.location.origin,
  // Looked up per call so tests can replace fetch.
  fetch: (request) => globalThis.fetch(request),
})

// Echo the CSRF cookie in a header, which another website cannot do.
api.use({
  onRequest({ request }) {
    const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1]
    if (token && request.method !== 'GET') request.headers.set('X-XSRF-TOKEN', decodeURIComponent(token))
    return request
  },
})

/** The server's error code, used to pick a translated message. */
export function errorCode(error: unknown): string {
  return (error as { code?: string } | undefined)?.code ?? 'unknown'
}
