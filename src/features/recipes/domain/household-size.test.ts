import { describe, expect, it } from "vitest";
import cases from "../../../../shared-data/test-cases/recipe-scale.json";
import {
	newRecipeYieldText,
	resolveWantedYield,
	usesHouseholdSize,
} from "./household-size";

describe("usesHouseholdSize", () => {
	it.each([
		[{ yieldText: "2人分" }, true],
		[{ yieldText: "4人前" }, false],
		[{ yieldText: "12個" }, false],
		[{ yieldText: "18cmの型1台" }, false],
		[{ yieldText: "作りやすい分量" }, false],
		[{ yieldText: "2人分", scalable: false }, false],
	])("%j は %s", (recipe, expected) => {
		expect(usesHouseholdSize(recipe)).toBe(expected);
	});
});

describe("newRecipeYieldText", () => {
	it.each([
		[3, "3人分"],
		[null, "2人分"],
	])("うちの人数 %s なら %s", (householdSize, expected) => {
		expect(newRecipeYieldText(householdSize)).toBe(expected);
	});
});

describe("resolveWantedYield（アプリと共通のデータ）", () => {
	it.each(cases.wantedYields)(
		"$title",
		({ yieldText, scalable, chosen, householdSize, expected }) => {
			expect(
				resolveWantedYield({
					recipe: { yieldText, scalable },
					urlWanted: chosen ?? undefined,
					householdSize,
				}) ?? null,
			).toBe(expected);
		},
	);
});
