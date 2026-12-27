import * as v from "valibot";
import { describe, expect, it } from "vitest";
import { convertToStock } from "../../../../shared-data/test-cases/inventory-conversion.json";
import {
	convertAmountToStockQuantity,
	convertToStockQuantity,
} from "./convert-to-stock-quantity";
import { findIngredientCatalogEntry } from "./ingredient-catalog";

// アプリ（Kotlin）も、同じデータで確かめる。name が null なら、カタログを使わない。
describe("convertToStockQuantity", () => {
	it.each(convertToStock)(
		"$name：$quantity $unitLabel → $stockUnitCode（$stockUnitLabel）= $expected",
		({ name, expected, stockUnitCode, ...input }) => {
			const entry =
				name === null ? undefined : findIngredientCatalogEntry(name);

			expect(entry === undefined).toBe(name === null);
			expect(
				convertToStockQuantity(
					{
						...input,
						stockUnitCode: v.parse(
							v.picklist(["count", "g", "ml"]),
							stockUnitCode,
						),
					},
					entry,
				),
			).toBe(expected);
		},
	);

	it("数量が無限・NaN のときは、換算しない", () => {
		for (const quantity of [Number.NaN, Number.POSITIVE_INFINITY]) {
			expect(
				convertToStockQuantity({
					quantity,
					unitLabel: "g",
					stockUnitCode: "g",
				}),
			).toBeNull();
		}
	});
});

describe("convertAmountToStockQuantity（括弧の言い換え）", () => {
	const chickenThigh = findIngredientCatalogEntry("鶏もも肉");

	it.each([
		{
			title:
				"在庫が g なら、「1枚(300g)」は書いてある 300g で比べる（カタログの目安の 250g を使わない）",
			amount: {
				quantity: 1,
				unitLabel: "枚",
				alternate: { quantity: 300, unitLabel: "g" },
			},
			stock: { stockUnitCode: "g" as const },
			expected: 300,
		},
		{
			title:
				"在庫が枚なら、「300g(2枚)」は書いてある 2枚で比べる（カタログなら 1.2枚）",
			amount: {
				quantity: 300,
				unitLabel: "g",
				alternate: { quantity: 2, unitLabel: "枚" },
			},
			stock: { stockUnitCode: "count" as const, stockUnitLabel: "枚" },
			expected: 2,
		},
		{
			title: "どちらもそのまま比べられるなら、主の分量",
			amount: {
				quantity: 300,
				unitLabel: "g",
				alternate: { quantity: 0.3, unitLabel: "kg" },
			},
			stock: { stockUnitCode: "g" as const },
			expected: 300,
		},
		{
			title: "言い換えがなければ、今までどおりカタログで換算する",
			amount: { quantity: 1, unitLabel: "枚" },
			stock: { stockUnitCode: "g" as const },
			expected: convertToStockQuantity(
				{ quantity: 1, unitLabel: "枚", stockUnitCode: "g" },
				chickenThigh,
			),
		},
	])("$title", ({ amount, stock, expected }) => {
		expect(expected).not.toBeNull();
		expect(convertAmountToStockQuantity(amount, stock, chickenThigh)).toBe(
			expected,
		);
	});
});
