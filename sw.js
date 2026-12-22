/* =============================================================
   Service Worker — مشغل القرآن الكريم (الإصدار المحترف v28)
   - ملفات التطبيق: Stale-While-Revalidate (عرض فوري + تحديث بالخلفية)
   - بيانات APIs (mp3quran / quran.com): Network-First مع رجوع للكاش عند انقطاع الإنترنت
   - خطوط المصحف (QCF Fonts) وخط التجويد الملوّن: Cache-First بسعة تخزين موسعة (604 صفحة)
   - صور المصحف: Cache-First بسعة تخزين موسعة (604 صفحة)
   - الملفات الصوتية mp3: تقديم فوري من AUDIO_CACHE إن تم تنزيلها مسبقاً، وإلا تمرير مباشر للتدفق
============================================================= */
const VERSION = 'v28';
const APP_CACHE = 'quran-app-v37';
const DATA_CACHE = 'quran-data-' + VERSION;
const IMG_CACHE = 'quran-img-' + VERSION;
const QCF_CACHE = 'quran-qcf-' + VERSION;
const AUDIO_CACHE = 'quran-audio-' + VERSION;

const APP_ASSETS = [
  './',
  './index.html',
  './style.css',
  './script.js',
  './mp3quran.js',
  './qcf-data.js',
  './qcf4-data.js', './hafs-words.js', './fonts/AmiriQuran-Regular.ttf', './fonts/me_quran.ttf', './fonts/qcf4/QCF4_QBSML.woff2', './fonts/qcf4/QCF4_Hafs_01_W.woff2',
  './manifest.json',
  './icon.svg',
  './icon.png'
];

const API_HOSTS = [
  'api.mp3quran.net',
  'api.alquran.cloud',
  'api.quran.com',
  'api.quranpedia.net',
  'api.allorigins.win'
];

const IMG_HOSTS = [
  'www.islamicbook.ws',
  'newapi.hefzmoyaser.net',
  'raw.githubusercontent.com',
  'cdn.aayaat.net',
  'quran.yousefheiba.com',
  'quran.islam-db.com',
  'surahquran.com'
];

const FONT_HOSTS = ['fonts.googleapis.com', 'fonts.gstatic.com'];
const QCF_HOSTS = ['cdn.jsdelivr.net', 'raw.githubusercontent.com', 'quranpedia.net'];

self.addEventListener('install', e => {
  e.waitUntil(
    caches.open(APP_CACHE)
      .then(c => c.addAll(APP_ASSETS))
      .catch(err => console.warn('PWA Precache fallback:', err))
  );
  self.skipWaiting();
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys()
      .then(keys => Promise.all(
        keys.filter(k => ['quran-app-v28','quran-app-v29','quran-app-v30','quran-app-v31','quran-app-v32','quran-app-v33'].includes(k)).map(k => caches.delete(k))
      ))
      .then(() => self.clients.claim())
  );
});

async function networkFirst(req, cacheName) {
  const cache = await caches.open(cacheName);
  try {
    const fresh = await fetch(req);
    if (fresh && fresh.ok) cache.put(req, fresh.clone());
    return fresh;
  } catch (err) {
    const hit = await cache.match(req);
    if (hit) return hit;
    throw err;
  }
}

async function cacheFirst(req, cacheName, maxEntries) {
  const cache = await caches.open(cacheName);
  const hit = await cache.match(req);
  if (hit) return hit;
  try {
    const fresh = await fetch(req);
    if (fresh && (fresh.ok || fresh.type === 'opaque')) {
      cache.put(req, fresh.clone());
      if (maxEntries) trimCache(cache, maxEntries);
    }
    return fresh;
  } catch (err) {
    if (hit) return hit;
    throw err;
  }
}

async function trimCache(cache, max) {
  try {
    const keys = await cache.keys();
    if (keys.length > max) {
      await cache.delete(keys[0]);
      return trimCache(cache, max);
    }
  } catch {}
}

async function staleWhileRevalidate(req, cacheName) {
  const cache = await caches.open(cacheName);
  const hit = await cache.match(req);
  const fetching = fetch(req)
    .then(res => {
      if (res && res.ok) cache.put(req, res.clone());
      return res;
    })
    .catch(() => null);
  return hit || (await fetching) || Response.error();
}

// Media elements issue byte-range requests when seeking in a downloaded file.
async function audioRange(response, range) {
  const match = /^bytes=(\d*)-(\d*)$/.exec(range);
  if (!match || response.status !== 200 || !(match[1] || match[2])) return response;
  const blob = await response.blob();
  const start = match[1] ? Number(match[1]) : Math.max(0, blob.size - Number(match[2]));
  const end = match[1] && match[2] ? Math.min(blob.size - 1, Number(match[2])) : blob.size - 1;
  if (start > end) return new Response(null, { status: 416, headers: { 'Content-Range': 'bytes */' + blob.size } });
  return new Response(blob.slice(start, end + 1), {
    status: 206,
    headers: {
      'Accept-Ranges': 'bytes',
      'Content-Range': 'bytes ' + start + '-' + end + '/' + blob.size,
      'Content-Type': blob.type || 'audio/mpeg',
      'Content-Length': String(end - start + 1)
    }
  });
}

self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;

  let url;
  try { url = new URL(req.url); } catch { return; }

  // الملفات الصوتية: إن كانت منزّلة مسبقاً في AUDIO_CACHE نقدّمها فوراً (يدعم العمل بلا إنترنت)، وإلا يمررها المتصفح مباشرة
  if (url.pathname.endsWith('.mp3')) {
    e.respondWith((async () => {
      try {
        const audioCache = await caches.open(AUDIO_CACHE);
        const cachedResp = await audioCache.match(req.url, { ignoreSearch: true });
        if (cachedResp) return await audioRange(cachedResp, req.headers.get('range'));
      } catch {}
      return fetch(req);
    })());
    return;
  }

  // ملفات التطبيق الأساسية (نفس النطاق)
  if (url.origin === location.origin) {
    if (req.mode === 'navigate') {
      e.respondWith(networkFirst(req, APP_CACHE).catch(() => caches.match('./index.html')));
    } else {
      e.respondWith(staleWhileRevalidate(req, APP_CACHE));
    }
    return;
  }

  // استدعاءات الـ APIs: Network-First
  if (API_HOSTS.includes(url.hostname)) {
    e.respondWith(networkFirst(req, DATA_CACHE).catch(() => caches.match(req).then(hit => hit || Response.error())));
    return;
  }

  // خطوط المصحف والتجويد (سعة كاملة حتى 1300 ملف للخطين)
  if (QCF_HOSTS.includes(url.hostname) && (/\.(woff2?|otf|ttf)$/i.test(url.pathname) || url.pathname.includes('/fonts/'))) {
    e.respondWith(cacheFirst(req, QCF_CACHE, 1300).catch(() => Response.error()));
    return;
  }

  // خطوط جوجل والخطوط الأخرى
  if (FONT_HOSTS.includes(url.hostname) || /\.(woff2?|otf|ttf)$/i.test(url.pathname)) {
    e.respondWith(cacheFirst(req, QCF_CACHE, 1300).catch(() => Response.error()));
    return;
  }

  // صور المصحف (سعة كاملة حتى 650 صفحة)
  if (IMG_HOSTS.includes(url.hostname)) {
    e.respondWith(cacheFirst(req, IMG_CACHE, 650).catch(() => Response.error()));
    return;
  }
});
