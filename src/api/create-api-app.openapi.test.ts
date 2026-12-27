import { betterAuth } from "better-auth";
import { bearer, emailOTP, openAPI } from "better-auth/plugins";
import { generateSpecs } from "hono-openapi";
import { describe, expect, it } from "vitest";

import { createTestApiApp } from "#/api/testing/create-test-api-app";

// 契約は、リポジトリの直下の openapi/ に置く（アプリが、ここから型を作る）。書き出し直しは `nr test -u`。
const contractDirectory = "../../openapi";

// アプリが使う API の入口（ほかの入口は、その機能をアプリに移すときに、応答の形を書いてから足す）。
const usedApiPaths = [
	"/api/v1/meta",
	"/api/v1/shopping/sync/push",
	"/api/v1/shopping/sync/pull",
	"/api/v1/inventory/adjustments",
	"/api/v1/inventory/items",
	"/api/v1/inventory/items/tracking-mode",
	"/api/v1/inventory/items/delete",
	"/api/v1/inventory/items/rename",
	"/api/v1/inventory/items/category",
	"/api/v1/inventory/items/stock-unit",
	"/api/v1/inventory/lots/update",
	"/api/v1/inventory/purchases",
	"/api/v1/me/profile",
	"/api/v1/recipes",
	"/api/v1/recipes/view",
	"/api/v1/recipes/household-size",
	"/api/v1/recipes/linked",
	"/api/v1/recipes/shopping-plan",
	"/api/v1/recipes/cook-plan",
	"/api/v1/recipes/makeable",
	"/api/v1/recipes/linkable-users",
	"/api/v1/recipes/linkable-users/recipes",
	"/api/v1/recipes/public",
	"/api/v1/recipes/unlock",
	"/api/v1/recipes/passphrase",
	"/api/v1/recipes/passphrase/regenerate",
	"/api/v1/recipes/delete",
	"/api/v1/recipes/draft",
	"/api/v1/recipes/draft/check",
	"/api/v1/recipes/draft/fork",
	"/api/v1/recipes/draft/save",
	"/api/v1/recipes/parent-changes",
	"/api/v1/recipes/parent-changes/apply",
	"/api/v1/recipes/parent-changes/dismiss",
	"/api/v1/reports/recipes",
	"/api/v1/reports/users",
	"/api/v1/recipes/cooks",
	"/api/v1/recipes/cooks/cancel",
	"/api/v1/recipes/cooks/stats",
	"/api/v1/inventory/made-recipes/stock",
	"/api/v1/inventory/recipe-consumptions/correct",
	"/api/v1/inventory/recipe-consumptions/undo",
];

// アプリが使う Better Auth の入口。
const usedAuthPaths = [
	"/email-otp/send-verification-otp",
	"/sign-in/email-otp",
	"/get-session",
	"/sign-out",
];

function toJsonFile(
	value: unknown,
	replacer?: (key: string, value: unknown) => unknown,
): string {
	return `${JSON.stringify(value, replacer, 2)}\n`;
}

// 「ほかの欄も受け付ける」（additionalProperties: {}）を外す。アプリの型の生成器（openapi-generator）が、
// これの付いた object をコンパイルできない Kotlin にするため。アプリが送る欄・受け取る欄は変わらない。
function withoutOpenAdditionalProperties(key: string, value: unknown): unknown {
	const isEmptyObject =
		typeof value === "object" &&
		value !== null &&
		Object.keys(value).length === 0;

	return key === "additionalProperties" && isEmptyObject ? undefined : value;
}

function pickPaths<Path>(
	paths: Record<string, Path>,
	used: readonly string[],
): Record<string, Path> {
	return Object.fromEntries(
		Object.entries(paths).filter(([path]) => used.includes(path)),
	);
}

describe("API の契約（OpenAPI）", () => {
	it("書き出した契約が、今のルートと合っている", async () => {
		const specs = await generateSpecs(createTestApiApp(), {
			documentation: { info: { title: "recipion API", version: "1" } },
			// 入力の誤りの 400 は、各ルートで ApiError の形を書く（自動で足される形は、実際の応答と違う）。
			defaultValidationErrorResponse: false,
		});
		const paths = pickPaths(specs.paths, usedApiPaths);

		expect(Object.keys(paths).sort()).toEqual([...usedApiPaths].sort());
		await expect(toJsonFile({ ...specs, paths })).toMatchFileSnapshot(
			`${contractDirectory}/recipion-api.json`,
		);
	});

	it("書き出した Better Auth の契約が、今の版と合っている", async () => {
		// 本番の設定には openAPI() を入れない（/api/auth/reference を公開しないため）。同じプラグインに足した、契約を出すためだけの設定。
		const auth = betterAuth({
			secret: "openapi-contract-test-secret-0000000000",
			plugins: [
				emailOTP({ sendVerificationOTP: async () => {} }),
				bearer(),
				openAPI(),
			],
		});
		const schema = await auth.api.generateOpenAPISchema();
		const paths = pickPaths(schema.paths, usedAuthPaths);

		expect(Object.keys(paths).sort()).toEqual([...usedAuthPaths].sort());
		await expect(
			toJsonFile({ ...schema, paths }, withoutOpenAdditionalProperties),
		).toMatchFileSnapshot(`${contractDirectory}/better-auth.json`);
	});
});
