const CACHE_NAME = "fujirecipe-web-v34";

self.addEventListener("install", (event) => {
  self.skipWaiting();
});

self.addEventListener("message", (event) => {
  if (event.data && event.data.type === "SKIP_WAITING") {
    self.skipWaiting();
  }
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.pathname.endsWith("version.json")) {
    event.respondWith(fetch(req, { cache: "no-store" }));
    return;
  }
  if (url.origin === self.location.origin) {
    const fetchReq = req.mode === "navigate" || url.pathname.includes("/recipes/")
      ? fetch(req, { cache: "no-store" })
      : fetch(req);
    event.respondWith(
      fetchReq
        .then((res) => {
          if (res.ok) {
            const copy = res.clone();
            event.waitUntil(caches.open(CACHE_NAME).then((c) => c.put(req, copy)));
          }
          return res;
        })
        .catch(async () => {
          const hit = await caches.match(req, { ignoreSearch: true });
          if (hit) return hit;
          if (req.mode === "navigate") {
            const shell = await caches.match("/fujifilm-recipe-creator/", { ignoreSearch: true });
            if (shell) return shell;
          }
          return new Response("Offline", { status: 503, statusText: "Offline" });
        })
    );
  }
});
