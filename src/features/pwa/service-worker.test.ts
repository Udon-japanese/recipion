import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";
import { describe, expect, it } from "vitest";

const source = readFileSync("public/sw.js", "utf8");

type FetchEvent = {
	request: { method: string; url: string; mode: string };
	respondWith: (response: Promise<Response>) => void;
	waitUntil: (work: Promise<unknown>) => void;
};

const fail = async () => {
	throw new Error("キャッシュを使えません");
};

// public/sw.js をそのまま動かし、/assets/ の JS を1つ取りに行ったときの応答を返す。
async function requestAsset(
	brokenCaches: Record<string, unknown>,
	navigator: { onLine: boolean; userAgent: string } = {
		onLine: true,
		userAgent: "Chrome/150.0",
	},
) {
	const handlers = new Map<string, (event: FetchEvent) => void>();
	const works: Promise<unknown>[] = [];
	let responded: Promise<Response> | undefined;

	runInNewContext(source, {
		self: {
			__APP_BUILD__: { id: "test", urls: [] },
			location: { origin: "https://app.test" },
			navigator,
			addEventListener: (type: string, handler: (event: FetchEvent) => void) =>
				handlers.set(type, handler),
		},
		importScripts: () => {},
		caches: {
			match: async () => undefined,
			keys: async () => [],
			open: async () => ({ put: async () => {} }),
			...brokenCaches,
		},
		fetch: async () => new Response("js"),
		URL,
	});
	handlers.get("fetch")?.({
		request: {
			method: "GET",
			url: "https://app.test/assets/a.js",
			mode: "cors",
		},
		respondWith: (response) => {
			responded = response;
		},
		waitUntil: (work) => works.push(work),
	});

	const body = await (await responded)?.text();
	await Promise.all(works);

	return body;
}

describe("サービスワーカー：ビルドしたファイルの取得", () => {
	it.each([
		["控えを保存できない", { open: async () => ({ put: fail }) }],
		["キャッシュを開けない", { open: fail }],
		["キャッシュを照合できない", { match: fail }],
		[
			"控えの中身が失われている（0バイト）",
			{ match: async () => new Response("") },
		],
	])("%s ときも、届いたファイルを画面に返す", async (_label, brokenCaches) => {
		expect(await requestAsset(brokenCaches)).toBe("js");
	});

	it("控えの中身を読めるときは、取りに行かずに控えを返す", async () => {
		expect(
			await requestAsset({ match: async () => new Response("控え") }),
		).toBe("控え");
	});

	it.each([
		["オンラインなら、ブラウザに直接読ませる", true, undefined],
		["オフラインなら、控えを返す", false, "控え"],
	])("Firefox では、%s", async (_label, onLine, expected) => {
		expect(
			await requestAsset(
				{ match: async () => new Response("控え") },
				{ onLine, userAgent: "Firefox/162.0" },
			),
		).toBe(expected);
	});
});
