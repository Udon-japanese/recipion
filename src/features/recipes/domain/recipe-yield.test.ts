import { describe, expect, it } from "vitest";
import cases from "../../../../shared-data/test-cases/recipe-scale.json";
import {
	parseRecipeYield,
	parseWantedYieldInput,
	ratioForYield,
	scaleRecipeYieldText,
	stepRecipeYield,
} from "./recipe-yield";

describe("できあがりの量（アプリと共通のデータ）", () => {
	it.each(cases.yields)("「$text」を読む", ({ text, expected }) => {
		expect(parseRecipeYield(text)).toEqual(expected);
	});

	it.each(cases.scaledYields)("$text の $ratio 倍は $expected", (testCase) => {
		expect(scaleRecipeYieldText(testCase.text, testCase.ratio)).toBe(
			testCase.expected,
		);
	});

	it.each(cases.wantedInputs)("打った「$text」は $expected", (testCase) => {
		expect(parseWantedYieldInput(testCase.text)).toBe(testCase.expected);
	});
});

describe("stepRecipeYield", () => {
	it.each([
		["4人分", 1, "5人分"],
		["4人分", -1, "3人分"],
		["18cmの型1台", 1, "18cmの型2台"],
		["1/2本分", 1, "1と1/2本分"],
	])("%s を %i すると %s", (text, delta, expected) => {
		expect(stepRecipeYield(text, delta)).toBe(expected);
	});

	it.each([
		["1人分", -1],
		["作りやすい分量", 1],
	])("%s は %i できない（null）", (text, delta) => {
		expect(stepRecipeYield(text, delta)).toBeNull();
	});
});

describe("ratioForYield", () => {
	it.each([
		["4人分", 2, 0.5],
		["4人分", 6, 1.5],
		["4人分", undefined, 1],
		["作りやすい分量", 2, 1],
		["4人分", 0, 1],
	])("%s を %s で見ると、割合は %d", (text, wanted, expected) => {
		expect(ratioForYield(text, wanted)).toBe(expected);
	});
});
