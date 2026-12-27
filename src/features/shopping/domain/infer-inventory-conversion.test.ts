import { describe, expect, it } from "vitest";
import { infer } from "../../../../shared-data/test-cases/inventory-conversion.json";
import { needsQuestion } from "../../../../shared-data/test-cases/inventory-purchase.json";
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
	it.each(needsQuestion)(
		"換算が未設定の $name（$unitLabel）は、聞く：$expected",
		({ name, unitLabel, expected }) => {
			expect(
				needsConversionQuestion({ name, unitLabel, inventoryConversion: null }),
			).toBe(expected);
		},
	);
});
