import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
	isServiceWorkerPaused,
	pauseServiceWorkerIfAtFault,
} from "./service-worker-recovery";

const url = "https://app.test/assets/shopping.js";
const now = Date.UTC(2026, 11, 31);
const dayMs = 24 * 60 * 60 * 1000;
const unregister = vi.fn(async () => true);

function stubServiceWorker(controller: object | null) {
	vi.stubGlobal("navigator", {
		serviceWorker: {
			controller,
			getRegistrations: async () => [{ unregister }],
		},
	});
}

beforeEach(() => {
	localStorage.clear();
	stubServiceWorker({});
});

afterEach(() => {
	vi.unstubAllGlobals();
	unregister.mockClear();
});

describe("pauseServiceWorkerIfAtFault", () => {
	it("画面では読めなかった JS を fetch で読めるなら、サービスワーカーを外し、しばらく登録しない", async () => {
		vi.stubGlobal("fetch", async () => new Response("js"));

		expect(await pauseServiceWorkerIfAtFault(url, now)).toBe(true);
		expect(unregister).toHaveBeenCalledTimes(1);
		expect(isServiceWorkerPaused(now + 6 * dayMs)).toBe(true);
		expect(isServiceWorkerPaused(now + 8 * dayMs)).toBe(false);
	});

	it.each([
		[
			"通信が切れている",
			{},
			async () => {
				throw new TypeError("network");
			},
		],
		[
			"ファイルがない（デプロイで入れ替わった）",
			{},
			async () => new Response("", { status: 404 }),
		],
		["サービスワーカーを通していない", null, async () => new Response("js")],
	])("%s ときは、外さない", async (_label, controller, fetchFile) => {
		stubServiceWorker(controller);
		vi.stubGlobal("fetch", fetchFile);

		expect(await pauseServiceWorkerIfAtFault(url, now)).toBe(false);
		expect(unregister).not.toHaveBeenCalled();
		expect(isServiceWorkerPaused(now)).toBe(false);
	});

	it("外したあとも失敗するときは、開き直しを繰り返さない", async () => {
		vi.stubGlobal("fetch", async () => new Response("js"));

		expect(await pauseServiceWorkerIfAtFault(url, now)).toBe(true);
		expect(await pauseServiceWorkerIfAtFault(url, now)).toBe(false);
	});
});
