import { describe, expect, it } from "vitest";
import { parse } from "../../../../shared-data/test-cases/ingredient-line.json";
import {
	parseAlternateAmount,
	parseAmountRange,
	parseIngredientLine,
} from "./parse-ingredient-line";

describe("parseIngredientLine（アプリと共通のデータ）", () => {
	it.each(parse)("$title", ({ lines }) => {
		for (const { input, ...expected } of lines) {
			expect(parseIngredientLine(input)).toEqual({
				rawText: input,
				...expected,
			});
		}
	});

	it("空行は無視する", () => {
		expect(parseIngredientLine("　 ")).toBeNull();
	});
});

describe("parseAmountRange", () => {
	it.each([
		["60~70g", { min: 60, max: 70 }],
		["60-70g", { min: 60, max: 70 }],
		["60〜70g", { min: 60, max: 70 }],
		["70から80g", { min: 70, max: 80 }],
		["大さじ4〜5", { min: 4, max: 5 }],
		["大さじ二〜三", { min: 2, max: 3 }],
		["1/2〜1個", { min: 0.5, max: 1 }],
		["約200~250ml", { min: 200, max: 250 }],
		["８０～１００ｇ", { min: 80, max: 100 }],
	])("%sの下限と上限を読む", (amountText, range) => {
		expect(parseAmountRange(amountText)).toEqual(range);
	});

	it.each(["200g", "大さじ1と1/2", "少々", "適量"])(
		"%sは、範囲ではない",
		(amountText) => {
			expect(parseAmountRange(amountText)).toBeNull();
		},
	);
});

describe("parseAlternateAmount", () => {
	it.each([
		{
			amountText: "1枚(250g)",
			expected: { quantity: 250, unitLabel: "g", range: null },
		},
		{
			amountText: "1枚(約250g)",
			expected: { quantity: 250, unitLabel: "g", range: null },
		},
		{
			amountText: "1枚（２５０ｇ）",
			expected: { quantity: 250, unitLabel: "g", range: null },
		},
		{
			amountText: "250g(1枚)",
			expected: { quantity: 1, unitLabel: "枚", range: null },
		},
		{
			amountText: "1/2個(100g)",
			expected: { quantity: 100, unitLabel: "g", range: null },
		},
		{
			amountText: "200g(二枚)",
			expected: { quantity: 2, unitLabel: "枚", range: null },
		},
		{
			amountText: "1袋(大さじ2)",
			expected: { quantity: 2, unitLabel: "大さじ", range: null },
		},
		{
			amountText: "1枚(200~250g)",
			expected: {
				quantity: null,
				unitLabel: "g",
				range: { min: 200, max: 250 },
			},
		},
	])(
		"括弧の中身の全体が分量なら、言い換えとして読む（$amountText）",
		({ amountText, expected }) => {
			expect(parseAlternateAmount(amountText)).toEqual(expected);
		},
	);

	it.each([
		"1丁(木綿)",
		"1個(大きめ)",
		"1丁(3cm角)",
		"少々(ひとつまみ)",
		"1枚(約250g・大きめ)",
		"4個(2人分)",
		"1枚",
	])("分量でない括弧・括弧なしは、言い換えにしない（%s）", (amountText) => {
		expect(parseAlternateAmount(amountText)).toBeNull();
	});
});
