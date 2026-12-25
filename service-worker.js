const CACHE = "benedict-v12";
const SHELL = ["./", "./index.html", "./app.css", "./app.js", "./home-sync.js", "./home-controls.js", "./film-checklist.js", "./ics-parser.js", "./planner.js", "./vendor/ical.min.js", "./olven.js", "./manifest.json", "./icon180.png", "./icon192.png", "./icon512.png"];
const APP_URLS = new Set(SHELL.map((file) => new URL(file, self.registration.scope).href));

self.addEventListener("install", (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    await cache.addAll(SHELL.map((file) => new Request(new URL(file, self.registration.scope), { cache: "reload" })));
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", (event) => {
  event.waitUntil((async () => {
    const cachesToDelete = (await caches.keys()).filter((name) => /^benedict-v\d+$/.test(name) && name !== CACHE);
    await Promise.all(cachesToDelete.map((name) => caches.delete(name)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  url.search = "";
  if (!APP_URLS.has(url.href)) return;
  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    try {
      const response = await fetch(request, { cache: "no-cache" });
      if (response.ok) await cache.put(url.href, response.clone());
      else if (response.status >= 500) return await cache.match(url.href) || response;
      return response;
    } catch {
      return await cache.match(url.href) || Response.error();
    }
  })());
});
