// Jolimate service worker. Its only jobs: make the app installable, and open the
// app screen again quickly (and with a friendly shell when the phone is offline).
//
// Privacy rule: company data is NEVER stored here. Anything under /api is always
// fetched live from the server and is never put in the cache. Only the app's own
// files (pages, scripts, styles, icons) are cached.

const CACHE = 'jolimate-shell-v2'

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(['/', '/manifest.webmanifest', '/icon-192.png'])))
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((names) => Promise.all(names.filter((name) => name !== CACHE).map((name) => caches.delete(name))))
      .then(() => self.clients.claim()),
  )
})

self.addEventListener('fetch', (event) => {
  const request = event.request
  if (request.method !== 'GET') return
  const url = new URL(request.url)
  if (url.origin !== self.location.origin) return
  // Never touch company data, API docs or anything else the server builds per person.
  if (url.pathname.startsWith('/api/') || url.pathname.startsWith('/v3/') || url.pathname.startsWith('/actuator')) return

  // Opening a screen: try the network, fall back to the saved app shell when offline.
  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request)
        .then((response) => {
          const copy = response.clone()
          void caches.open(CACHE).then((cache) => cache.put('/', copy))
          return response
        })
        .catch(() => caches.match('/')),
    )
    return
  }

  // Built files have a fingerprint in their name, so a saved copy is always right.
  event.respondWith(
    caches.match(request).then(
      (saved) =>
        saved ||
        fetch(request).then((response) => {
          if (response.ok && (url.pathname.startsWith('/assets/') || /\.(png|svg|webmanifest)$/.test(url.pathname))) {
            const copy = response.clone()
            void caches.open(CACHE).then((cache) => cache.put(request, copy))
          }
          return response
        }),
    ),
  )
})
