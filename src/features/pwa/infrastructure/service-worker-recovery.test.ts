import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
	isServiceWorkerPaused,
	pauseServiceWorkerIfAtFault,
} from "./service-worker-recovery";

const url = "https://app.test/assets/shopping.js";
const firefoxError = new TypeError(
	`error loading dynamically imported module: ${url}`,
);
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
	it("import は失敗したのに fetch では読めるなら、サービスワーカーを外し、しばらく登録しない", async () => {
		vi.stubGlobal("fetch", async () => new Response("js"));

		expect(await pauseServiceWorkerIfAtFault(firefoxError, now)).toBe(true);
		expect(unregister).toHaveBeenCalledTimes(1);
		expect(isServiceWorkerPaused(now + 6 * dayMs)).toBe(true);
		expect(isServiceWorkerPaused(now + 8 * dayMs)).toBe(false);
	});

	it.each([
		[
			"通信が切れている",
			firefoxError,
			{},
			async () => {
				throw new TypeError("network");
			},
		],
		[
			"ファイルがない（デプロイで入れ替わった）",
			firefoxError,
			{},
			async () => new Response("", { status: 404 }),
		],
		[
			"サービスワーカーを通していない",
			firefoxError,
			null,
			async () => new Response("js"),
		],
		[
			"どのファイルか分からない",
			new TypeError("Importing a module script failed."),
			{},
			async () => new Response("js"),
		],
	])("%s ときは、外さない", async (_label, error, controller, fetchFile) => {
		stubServiceWorker(controller);
		vi.stubGlobal("fetch", fetchFile);

		expect(await pauseServiceWorkerIfAtFault(error, now)).toBe(false);
		expect(unregister).not.toHaveBeenCalled();
		expect(isServiceWorkerPaused(now)).toBe(false);
	});
});
