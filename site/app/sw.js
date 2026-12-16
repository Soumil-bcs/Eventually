// Keeps the app working offline: the app files are cached, and the latest event feed is kept for when there is no connection.
const CACHE = "eventually-v1";
const SHELL = ["./", "index.html", "app.css", "app.js", "match.js", "manifest.webmanifest", "icon-192.png", "../icon.svg"];
self.addEventListener("install", e => { e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).then(() => self.skipWaiting())); });
self.addEventListener("activate", e => { e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))).then(() => self.clients.claim())); });
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET") return;
  if (url.origin === location.origin) {
    // App files: use the network when online so updates arrive, fall back to the cache offline.
    e.respondWith(fetch(e.request).then(r => { const c = r.clone(); caches.open(CACHE).then(x => x.put(e.request, c)); return r; }).catch(() => caches.match(e.request)));
  }
});
