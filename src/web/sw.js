// The desktop owns all edits and serves the current editor on every launch.
// Never cache pairing, commands, media, library contents or editor sessions.
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  event.waitUntil((async () => {
    const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
    const editor = windows.find((client) => ['/', '/index.html'].includes(new URL(client.url).pathname))
    if (editor) await editor.focus()
    else await self.clients.openWindow('/')
  })())
})

const cacheName = 'cutline-offline-v2'
self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(cacheName)
      .then((cache) => cache.addAll(['/offline.html', '/icon-192.png', '/touch.js']))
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
  } else if (['/icon-192.png', '/touch.js'].includes(url.pathname)) {
    event.respondWith(fetch(request).catch(() => caches.match(url.pathname)))
  }
})
