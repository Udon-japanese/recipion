import { type BrowserContext, expect, type Page, test } from "@playwright/test";

// public/sw.js の NAVIGATION_TIMEOUT_MS と合わせる。
const navigationTimeoutMs = 3000;

// サービスワーカーが、この画面を制御するまで待つ（初回は、有効になったあとの claim で制御される）。
async function waitForServiceWorker(page: Page) {
	await page.goto("/shopping");
	await page.evaluate(async () => {
		await navigator.serviceWorker.ready;
	});
	await page.reload();
	await expect
		.poll(() => page.evaluate(() => Boolean(navigator.serviceWorker.controller)))
		.toBe(true);
}

// 画面を開くのにかかった時間（ms）と、応答の状態。
async function timeNavigation(page: Page, path: string) {
	const start = Date.now();
	const response = await page.goto(path);

	return { status: response?.status(), elapsed: Date.now() - start };
}

// サービスワーカーが、ネットワークへ取りに行ったナビゲーションの数。
function countServiceWorkerFetches(context: BrowserContext, path: string) {
	const counter = { count: 0 };

	context.on("request", (request) => {
		if (request.serviceWorker() && new URL(request.url()).pathname === path) {
			counter.count += 1;
		}
	});

	return counter;
}

test.describe("画面を開く（ナビゲーション）", () => {
	test.beforeEach(async ({ page }) => {
		await waitForServiceWorker(page);
	});

	test("オンラインでは、ネットワークへ取りに行く（いつも最新）", async ({
		context,
		page,
	}) => {
		const fetches = countServiceWorkerFetches(context, "/shopping");

		await page.goto("/shopping");

		expect(fetches.count).toBeGreaterThan(0);
	});

	test("オフラインでは、待たずに、キャッシュの画面を出す（静的な写しの画面・サーバーで描く画面）", async ({
		context,
		page,
	}) => {
		await context.setOffline(true);

		for (const path of ["/shopping", "/recipes"]) {
			const { status, elapsed } = await timeNavigation(page, path);

			expect(status).toBe(200);
			expect(elapsed).toBeLessThan(1000);
		}

		await expect(page.locator("body")).not.toBeEmpty();
	});

	test("オフラインで「/」（PWA の start_url）を開くと、買い物メモに移る。戻る履歴に「/」は残らない", async ({
		context,
		page,
	}) => {
		await context.setOffline(true);

		const before = await page.evaluate(() => history.length);

		await page.goto("/");
		await expect(page).toHaveURL(/\/shopping$/u);
		await expect(
			page.getByRole("heading", { name: "買い物メモ" }).first(),
		).toBeVisible();
		expect(await page.evaluate(() => history.length)).toBe(before + 1);
	});

	test("応答が遅いとき（つながるが届かない）は、上限の時間でキャッシュに切り替える", async ({
		context,
		page,
	}) => {
		// サービスワーカーが出す要求も、context.route で止められる（Chromium。Playwright の資料）。
		await context.route("**/shopping", async (route) => {
			await new Promise((resolve) => setTimeout(resolve, 10_000));
			await route.continue();
		});

		const { status, elapsed } = await timeNavigation(page, "/shopping");

		expect(status).toBe(200);
		expect(elapsed).toBeGreaterThanOrEqual(navigationTimeoutMs - 200);
		expect(elapsed).toBeLessThan(navigationTimeoutMs + 2000);
	});
});

test.describe("前のビルドのキャッシュ", () => {
	// サービスワーカーを登録しない画面（テキストのファイル）で、前のビルドのキャッシュを2つ作ってから、アプリを開く。
	// （本物の更新は、サービスワーカーの本体の取り直しを Playwright で差し替えられないため、有効になるときの扱いだけを見る。）
	test("1つ前だけを残し、そのファイルは使える。画面の HTML には使わない", async ({
		context,
		page,
	}) => {
		await page.goto("/robots.txt");
		await page.evaluate(async () => {
			const older = await caches.open("recipion-build-older0000");

			await older.put("/assets/older-only.js", new Response("older"));

			const previous = await caches.open("recipion-build-previous00");

			await previous.put(
				"/assets/previous-only.js",
				new Response("previous", {
					headers: { "Content-Type": "text/javascript" },
				}),
			);
			await previous.put(
				"/shopping",
				new Response("<p>前のビルドの画面</p>", {
					headers: { "Content-Type": "text/html" },
				}),
			);
		});

		await waitForServiceWorker(page);

		const names = await page.evaluate(() => caches.keys());

		expect(names).not.toContain("recipion-build-older0000");
		expect(names).toContain("recipion-build-previous00");
		expect(names.filter((name) => name.startsWith("recipion-build-"))).toHaveLength(
			2,
		);

		// 更新の前から開いている画面が、あとで読み込む前のビルドのファイルは、キャッシュから出る。
		expect(
			await page.evaluate(async () =>
				(await fetch("/assets/previous-only.js")).text(),
			),
		).toBe("previous");

		// オフラインで開く画面は、今のビルドのもの（前のビルドの HTML を出さない）。
		await context.setOffline(true);
		await page.goto("/shopping");

		await expect(page.getByText("前のビルドの画面")).toHaveCount(0);
	});
});

for (const [label, file] of [
	["画面の JS", "shopping"],
	["アプリ本体の JS", "index"],
]) test(`サービスワーカーが、${label} を渡せないときは、外して開き直す。次に開いても、登録し直さない`, async ({
	page,
}) => {
	await waitForServiceWorker(page);
	// fetch では読めるが、画面では読めない応答（JS ではない種類）を、控えに入れる。
	await page.evaluate(async (name) => {
		const pattern = new RegExp(`/assets/${name}-[^/]+\\.js$`, "u");

		for (const cacheName of await caches.keys()) {
			const cache = await caches.open(cacheName);

			for (const { url } of await cache.keys()) {
				if (pattern.test(url)) {
					await cache.put(
						url,
						new Response("壊れた控え", {
							headers: { "Content-Type": "text/plain" },
						}),
					);
				}
			}
		}
	}, file);

	const countRegistrations = () =>
		page.evaluate(
			async () => (await navigator.serviceWorker.getRegistrations()).length,
		);

	await page.goto("/shopping");
	await expect(page.getByText("買うものはまだありません。")).toBeVisible();
	expect(await countRegistrations()).toBe(0);

	await page.reload();
	await expect(page.getByText("買うものはまだありません。")).toBeVisible();
	expect(await countRegistrations()).toBe(0);
});

test("アプリ本体の JS が届かないときは、待たせ続けず、読み込み直しを出す", async ({
	page,
}) => {
	await page.route("**/assets/index-*.js", (route) => route.abort());
	await page.goto("/shopping");

	await expect(page.getByText("アプリを読み込めませんでした。")).toBeVisible();

	// 案内のあいだは止まって待つ。
	const pose = () =>
		page.locator("#launch i").evaluate((body) => body.style.transform);

	await expect.poll(pose).not.toBe("");

	const restingPose = await pose();

	await page.waitForTimeout(500);
	expect(await pose()).toBe(restingPose);

	// 押したら、次の画面が届くまで跳ねる（移動中の画面は Playwright から見られないので、画面の中で数えて残す）。
	await page.evaluate(() => {
		const poses = new Set<string>();
		const body = document.querySelector<HTMLElement>("#launch i");

		setInterval(() => poses.add(body?.style.transform ?? ""), 50);
		window.addEventListener("pagehide", () =>
			sessionStorage.setItem("poseCount", String(poses.size)),
		);
	});
	await page.unroute("**/assets/index-*.js");
	await page.route("**/shopping", async (route) => {
		await new Promise((resolve) => setTimeout(resolve, 1000));
		await route.continue();
	});
	await page.getByRole("button", { name: "もう一度読み込む" }).click();
	await expect(page.getByText("買うものはまだありません。")).toBeVisible();
	expect(
		Number(await page.evaluate(() => sessionStorage.getItem("poseCount"))),
	).toBeGreaterThan(5);
});
