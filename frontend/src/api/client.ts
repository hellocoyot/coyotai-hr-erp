import createClient from 'openapi-fetch'
import type { paths } from './schema'

/** Typed client. Regenerate the types with `npm run api:generate`. */
export const api = createClient<paths>({
  baseUrl: window.location.origin,
  // Looked up per call so tests can replace fetch.
  fetch: (request) => globalThis.fetch(request),
})
