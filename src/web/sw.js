// The desktop owns all edits and serves the current editor on every launch.
// Never cache pairing, commands, media, library contents or editor sessions.
const cacheName = 'cutline-offline-v1'
self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(cacheName)
      .then((cache) => cache.addAll(['/offline.html', '/icon-192.png']))
      .then(() => self.skipWaiting()),
  )
})
self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((key) => key.startsWith('cutline-offline-') && key !== cacheName)
            .map((key) => caches.delete(key)),
        ),
      )
      .then(() => self.clients.claim()),
  )
})
self.addEventListener('fetch', (event) => {
  const { request } = event
  const url = new URL(request.url)
  if (url.origin !== self.location.origin || request.method !== 'GET') return
  if (request.mode === 'navigate' && ['/', '/index.html'].includes(url.pathname)) {
    event.respondWith(fetch(request).catch(() => caches.match('/offline.html')))
  } else if (url.pathname === '/icon-192.png') {
    event.respondWith(fetch(request).catch(() => caches.match('/icon-192.png')))
  }
})
