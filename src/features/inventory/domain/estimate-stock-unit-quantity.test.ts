import { describe, expect, it } from "vitest";

import {
	allowsCustomStockUnit,
	listStockUnitOptions,
	type StockUnitOption,
} from "#/features/ingredients/domain/list-stock-unit-options";
import cases from "../../../../shared-data/test-cases/stock-unit-change.json";
import { estimateStockUnitQuantity } from "./estimate-stock-unit-quantity";

// アプリ（StockUnitChangeTest.kt）と同じ例で確かめる。
describe("在庫の単位を変える", () => {
	it.each(cases.options)("選べる単位：$ingredientName", (example) => {
		expect(listStockUnitOptions(example.ingredientName)).toEqual(example.units);
		expect(allowsCustomStockUnit(example.ingredientName)).toBe(
			example.allowsCustom,
		);
	});

	it.each(cases.estimates)("換算した目安：$name", (example) => {
		expect(
			estimateStockUnitQuantity(
				example.ingredientName,
				example.quantity,
				example.from as StockUnitOption,
				example.to as StockUnitOption,
			),
		).toBe(example.expected);
	});
});
