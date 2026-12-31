const ROOT = new URL(self.registration.scope);
const PREFIX = 'vaultflow-pwa:' + ROOT.pathname + ':';
const CACHE = PREFIX + 'v3';
const shellUrl = new URL('index.html', ROOT).href;
const SHELL = ['./', 'index.html', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png', 'icons/favicon.png']
  .map(path => new URL(path, ROOT).href);

self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', event => {
  event.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(key => key.startsWith(PREFIX) && key !== CACHE).map(key => caches.delete(key))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', event => {
  const req = event.request;
  const url = new URL(req.url);
  if (req.method !== 'GET' || url.origin !== ROOT.origin || !url.pathname.startsWith(ROOT.pathname)) return;
  const path = url.pathname.slice(ROOT.pathname.length);
  if (['api/', 'mcp', 's/'].some(prefix => path.startsWith(prefix))) return;
  if (path.startsWith('assets/') || path.startsWith('icons/')) {
    event.respondWith(caches.open(CACHE).then(async cache => {
      const hit = await cache.match(req);
      const network = fetch(req).then(response => {
        if (response.ok && !response.headers.get('content-type')?.includes('text/html')) {
          void cache.put(req, response.clone());
        }
        return response;
      });
      if (hit) {
        event.waitUntil(network.catch(() => undefined));
        return hit;
      }
      return network;
    }));
    return;
  }
  if (req.mode !== 'navigate') return;
  event.respondWith(caches.open(CACHE).then(cache => fetch(req)
    .then(response => {
      if (response.ok) void cache.put(shellUrl, response.clone());
      return response;
    })
    .catch(() => cache.match(shellUrl))));
});
