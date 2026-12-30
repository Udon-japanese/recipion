// ビルドごとに scripts/postbuild-app-shell.ts が生成する。
// self.__APP_BUILD__ = { id: ビルド ID, urls: 今回のビルドが出したファイルの一覧 }
// Service Worker は、iOS のアプリを出したら消す（docs/todo.md の「移行のコード」）。
importScripts("/sw-build.js");

const { id: BUILD_ID, urls: BUILD_URLS } = self.__APP_BUILD__;

// キャッシュ名にビルド ID を含める。新しいビルドのサービスワーカーが有効になると、2つ前より古いビルドのキャッシュを消す。
const CACHE_PREFIX = "recipion-build-";
const CACHE_NAME = `${CACHE_PREFIX}${BUILD_ID}`;

// オフラインで開く画面：SPA の入口（Vite がビルドした index.html）。どの画面も、これで開いて、ブラウザで描く。
// 配信側（Cloudflare Workers のアセット）は、/index.html を / へ 307 で転送する。
// リダイレクト済みの応答はナビゲーションに返せないため、転送先の URL を直接使う。
const SHELL_URL = "/";
const STATIC_URLS = ["/manifest.webmanifest", "/recipion-icon.svg"];

// 画面を開くとき、ネットワークを待つ時間の上限（Workbox の NetworkFirst の networkTimeoutSeconds と同じ考え方）。
// 電波が弱い（つながるが届かない）ときに、接続のタイムアウト（数十秒）まで待たず、キャッシュで開く。
// 値は仮。実機（Android の弱い電波）で計測して決める。
const NAVIGATION_TIMEOUT_MS = 3000;

// Firefox では、Service Worker が正しい JS を渡しても、画面が受け取りに失敗することがある
// （2026-12-31 に、画面を開けない人がいた。fetch では読める。原因は不明）。オンラインの間は、ブラウザに直接読ませる。
const LETS_BROWSER_LOAD_FILES = /Firefox\//.test(self.navigator.userAgent);

self.addEventListener("install", (event) => {
	event.waitUntil(
		(async () => {
			const cache = await caches.open(CACHE_NAME);

			// 1つでも取得できなければ、インストールは失敗し、古いサービスワーカーが使われ続ける。
			await cache.addAll(
				[SHELL_URL, ...STATIC_URLS, ...BUILD_URLS].map(
					(url) => new Request(url, { cache: "reload" }),
				),
			);

			await self.skipWaiting();
		})(),
	);
});

self.addEventListener("activate", (event) => {
	event.waitUntil(
		(async () => {
			// keys() は、作った順（MDN）。今のビルドと、その1つ前だけを残す。
			// 1つ前を残すのは、更新の前から開いている画面が、あとから読み込む前のビルドのファイル（/assets/）を、まだ使うため。
			const buildCaches = (await caches.keys()).filter(
				(cacheName) =>
					cacheName.startsWith(CACHE_PREFIX) && cacheName !== CACHE_NAME,
			);

			await Promise.all(
				buildCaches.slice(0, -1).map((cacheName) => caches.delete(cacheName)),
			);

			await self.clients.claim();
		})(),
	);
});

self.addEventListener("fetch", (event) => {
	const { request } = event;

	if (request.method !== "GET") {
		return;
	}

	const url = new URL(request.url);

	if (url.origin !== self.location.origin) {
		return;
	}

	if (request.mode === "navigate") {
		event.respondWith(handleNavigation(request));

		return;
	}

	if (LETS_BROWSER_LOAD_FILES && self.navigator.onLine) {
		return;
	}

	if (
		url.pathname.startsWith("/assets/") ||
		STATIC_URLS.includes(url.pathname)
	) {
		event.respondWith(handleAsset(event));
	}
});

// ビルドしたファイル（JS・CSS など）：キャッシュを優先し、なければ取りに行って、控えを残す。
// キャッシュは読めない・書けないことがある（容量の不足、ブラウザの設定など）。そのときも、届いたファイルは画面に返す。
async function handleAsset(event) {
	const { request } = event;
	const cachedResponse = await matchReadable(request).catch(() => undefined);

	if (cachedResponse) {
		return cachedResponse;
	}

	const response = await fetch(request);

	if (response.ok) {
		event.waitUntil(saveToCache(request, response.clone()).catch(() => {}));
	}

	return response;
}

// 中身を確かめた控え（この Service Worker が動いている間だけ覚える）。
const readableUrls = new Set();

// キャッシュから、中身を読める応答だけを返す。
// Firefox では、一覧は残ったまま中身のファイルだけが失われることがあり、「成功・0バイト」の応答が返る。
// そのまま渡すと読み込みに失敗し、通常の再読み込みでは直らない（2026-12-31 に再現）。
async function matchReadable(request, cacheName) {
	// 配信側が Vary: Origin を付けるため、取得経路（CORS の有無）が違うと、
	// 同じ URL でも既定では一致しない。URL だけで照合する。
	const options = { cacheName, ignoreVary: true };
	const response = await caches.match(request, options);
	const url = typeof request === "string" ? request : request.url;

	if (!response || readableUrls.has(url)) {
		return response;
	}

	if ((await response.blob()).size === 0) {
		return undefined;
	}

	readableUrls.add(url);

	// 中身を読んだ応答は渡せないので、取り直す。
	return caches.match(request, options);
}

async function saveToCache(request, response) {
	// 前のビルドのキャッシュに壊れた控えがあると、そちらが先に見つかるので、消してから入れる。
	for (const cacheName of await caches.keys()) {
		if (cacheName.startsWith(CACHE_PREFIX)) {
			const cache = await caches.open(cacheName);

			await cache.delete(request, { ignoreVary: true });
		}
	}

	const cache = await caches.open(CACHE_NAME);

	await cache.put(request, response);
}

// 画面の HTML は、今のビルドのキャッシュだけから探す（caches.match は、古いキャッシュから順に探すため。MDN）。
// 前のビルドの HTML は、今のビルドのファイルと合わない。
async function matchCurrentBuild(url) {
	return matchReadable(url, CACHE_NAME).catch(() => undefined);
}

// ネットワークで開けなかったときの画面：SPA の入口（どの画面も、これで開く）。
async function cachedNavigation() {
	return (
		(await matchCurrentBuild(SHELL_URL)) ??
		new Response("オフラインでアプリを起動できませんでした", {
			status: 503,
			headers: { "Content-Type": "text/plain; charset=utf-8" },
		})
	);
}

function waitFor(milliseconds) {
	return new Promise((resolve) => {
		setTimeout(() => resolve(null), milliseconds);
	});
}

// 画面を開く（ナビゲーション）。ネットワークを先に見る（オンラインなら、いつも最新）。
// - 端末がオフラインと分かっているとき（navigator.onLine が false）：待たずに、キャッシュ。
//   MDN のとおり onLine は目安なので、待つのをやめる判断にだけ使う。
// - 届かない・NAVIGATION_TIMEOUT_MS を過ぎた：キャッシュ。
// - サーバーが HTTP のエラー（メンテナンスの 503 など）を返した：そのまま返す（届いてはいるので）。
// 届いた HTML は、キャッシュに入れ直さない。サーバーのほうが新しいビルドのとき、今のビルドのファイルと合わない HTML が
// キャッシュに入ってしまうため（HTML は、ビルドごとに install で取り直す）。
async function handleNavigation(request) {
	if (!self.navigator.onLine) {
		return cachedNavigation();
	}

	try {
		const response = await Promise.race([
			fetch(request),
			waitFor(NAVIGATION_TIMEOUT_MS),
		]);

		return response ?? (await cachedNavigation());
	} catch {
		return cachedNavigation();
	}
}
