const cacheName = "syncmusic-offline-v3.0.0";
const files = ["/offline.html", "/offline.js", "/app-192.png", "/app-512.png", "/app-180.png"];
self.addEventListener("install", event => {
  event.waitUntil((async () => {
    const cache = await caches.open(cacheName);
    await cache.addAll(files.map(url => new Request(url, {cache:"reload"})));
    await self.skipWaiting();
  })());
});
self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    for (const key of await caches.keys()) {
      if (key.startsWith("syncmusic-offline-") && key !== cacheName) await caches.delete(key);
    }
    await self.clients.claim();
  })());
});
self.addEventListener("fetch", event => {
  const req = event.request;
  const url = new URL(req.url);
  if (req.method !== "GET" || url.origin !== self.location.origin) return;
  if (files.includes(url.pathname)) {
    event.respondWith(caches.match(url.pathname,{cacheName}).then(hit => hit || fetch(req)));
  } else if (req.mode === "navigate" && ["/","/login","/admin"].includes(url.pathname)) {
    event.respondWith(fetch(req).catch(() => caches.match("/offline.html",{cacheName})));
  }
});
