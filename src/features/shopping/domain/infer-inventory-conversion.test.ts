import { describe, expect, it } from "vitest";
import { infer } from "../../../../shared-data/test-cases/inventory-conversion.json";
import {
	inferInventoryConversion,
	needsConversionQuestion,
} from "./infer-inventory-conversion";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("inferInventoryConversion", () => {
	it.each(infer)("$name（$unitLabel）", ({ name, unitLabel, expected }) => {
		const conversion = inferInventoryConversion(name, unitLabel);

		if (expected === null) {
			expect(conversion).toBeNull();
		} else {
			expect(conversion).toMatchObject(expected);
		}
	});
});

describe("needsConversionQuestion", () => {
	it.each([
		{ name: "謎の食材", unitLabel: "g", expected: false },
		{ name: "謎の食材", unitLabel: "l", expected: false },
		{ name: "玉ねぎ", unitLabel: "g", expected: false },
		// 単位なし・袋は、決められても聞く（1個か1パックか、分からない）
		{ name: "卵", unitLabel: null, expected: true },
		{ name: "謎の食材", unitLabel: "袋", expected: true },
	])(
		"換算が未設定の $name（$unitLabel）は、聞く：$expected",
		({ name, unitLabel, expected }) => {
			expect(
				needsConversionQuestion({ name, unitLabel, inventoryConversion: null }),
			).toBe(expected);
		},
	);
});
