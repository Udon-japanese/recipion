import { describe, expect, it } from "vitest";
import { normalizeName } from "../../../../shared-data/test-cases/shopping-item-input.json";
import { normalizeIngredientName } from "./normalize-ingredient-name";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("normalizeIngredientName", () => {
	it.each(normalizeName)("「$name」→「$expected」", ({ name, expected }) => {
		expect(normalizeIngredientName(name)).toBe(expected);
	});

	it("空白だけの名前を拒否する", () => {
		expect(() => normalizeIngredientName("　 ")).toThrow(
			"食材名を入力してください",
		);
	});
});
