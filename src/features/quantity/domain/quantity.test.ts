import { describe, expect, it } from "vitest";
import {
	format,
	formatAmount,
	formatForInput,
	parse,
} from "../../../../shared-data/test-cases/quantity.json";
import {
	formatAmountForUnit,
	formatAmounts,
	formatQuantity,
	formatStockAmount,
	formatStockAmountWithUnit,
} from "./format-quantity";
import { parseQuantityInput } from "./parse-quantity-input";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("parseQuantityInput", () => {
	it.each(parse)("「$input」は $expected", ({ input, expected }) => {
		expect(parseQuantityInput(input)).toBe(expected);
	});
});

describe("formatQuantity", () => {
	it.each(format)("$value は「$expected」", ({ value, expected }) => {
		expect(formatQuantity(value)).toBe(expected);
	});

	it.each(formatForInput)(
		"入力欄用（桁区切りなし）：$value は「$expected」",
		({ value, expected }) => {
			expect(formatQuantity(value, { grouping: false })).toBe(expected);
		},
	);

	it("分数を使わない指定のときは、小数のまま", () => {
		expect(formatQuantity(0.5, { allowFractions: false })).toBe("0.5");
	});

	it("書式と読み取りが、往復できる", () => {
		for (const value of [0.5, 1.5, 0.25, 0.75, 2.333333, 0.125, 4]) {
			expect(parseQuantityInput(formatQuantity(value))).toBeCloseTo(value, 5);
		}
	});
});

describe("formatStockAmount", () => {
	it.each([
		// 個数は分数、g・ml は丸める（10 以上は整数、未満は小数第1位）
		[0.333333, "count", "1/3"],
		[2, "count", "2"],
		// 分数にならない個数は、小数第1位まで（ロットの換算で、ぴったり引いたとき）
		[1.818182, "count", "1.8"],
		[3.181818, "count", "3.2"],
		[333.333, "g", "333"],
		[1200.4, "g", "1,200"],
		[9.96, "ml", "10"],
		[2.345, "ml", "2.3"],
		[0.5, "g", "0.5"],
	] as const)("%s %s は %s", (value, stockUnitCode, expected) => {
		expect(formatStockAmount(value, stockUnitCode)).toBe(expected);
	});
});

// 個・本などは分数、重さ・体積は小数。1,000g 以上は kg、1,000ml・1,000cc 以上は L（表示だけ）。
describe("formatAmountForUnit", () => {
	it.each(formatAmount)(
		"$quantity $unit → $expected",
		({ quantity, unit, expected }) => {
			expect(formatAmountForUnit(quantity, unit)).toBe(expected);
		},
	);
});

describe("formatAmounts（範囲の両端）", () => {
	const plain = (quantity: number) =>
		formatQuantity(quantity, { grouping: false, allowFractions: false });

	it.each([
		{ quantities: [800, 1200], unit: "g", expected: ["800", "1200", "g"] },
		{ quantities: [1000, 1500], unit: "g", expected: ["1", "1.5", "kg"] },
		{ quantities: [1250, 1333], unit: "ml", expected: ["1.25", "1.333", "L"] },
		{ quantities: [-1500, -1000], unit: "g", expected: ["-1.5", "-1", "kg"] },
		{ quantities: [-500, 1500], unit: "g", expected: ["-500", "1500", "g"] },
		{ quantities: [0, 1500], unit: "g", expected: ["0", "1500", "g"] },
		{
			quantities: [1000, Number.POSITIVE_INFINITY],
			unit: "g",
			expected: ["1000", "∞", "g"],
		},
		{ quantities: [1000, 1500], unit: "個", expected: ["1000", "1500", "個"] },
	])("$quantities $unit", ({ quantities, unit, expected }) => {
		const display = formatAmounts(quantities, unit, plain, {
			grouping: false,
		});

		expect([...display.texts, display.unitLabel]).toEqual(expected);
	});
});

describe("formatStockAmountWithUnit（在庫の量は、今の丸めのあとで切り替える）", () => {
	it.each([
		{ quantity: 1333.333, code: "g", unit: "g", expected: "1.333kg" },
		{ quantity: 999.6, code: "g", unit: "g", expected: "1kg" },
		{ quantity: 999.4, code: "g", unit: "g", expected: "999g" },
		{ quantity: 2500, code: "ml", unit: "ml", expected: "2.5L" },
		{ quantity: 1500, code: "count", unit: "個", expected: "1,500個" },
		{ quantity: 1 / 3, code: "count", unit: "個", expected: "1/3個" },
	] as const)(
		"$quantity $unit → $expected",
		({ quantity, code, unit, expected }) => {
			expect(formatStockAmountWithUnit(quantity, code, unit)).toBe(expected);
		},
	);
});
