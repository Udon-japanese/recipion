import { describe, expect, it } from "vitest";
import { unitChips } from "../../../../shared-data/test-cases/shopping-item-input.json";
import {
	type ShoppingConversionDefaults,
	toConversionDefaultKey,
} from "./shopping-conversion-default";
import type { ShoppingItemMemories } from "./shopping-item-memory";
import { listShoppingUnitChips } from "./shopping-unit-chips";

type UsedUnit = { name: string; unitLabel: string; usedAt: number };

function key(name: string): string {
	return toConversionDefaultKey(name) ?? "";
}

// いつもの買い方の記憶。
function memories(entries: readonly UsedUnit[]): ShoppingItemMemories {
	return Object.fromEntries(
		entries.map(({ name, unitLabel, usedAt }) => [
			key(name),
			{
				nameKey: key(name),
				quantity: 1,
				unitLabel,
				categoryId: null,
				categoryAssignment: "automatic",
				usedAt,
			},
		]),
	);
}

// 換算の記憶。
function conversions(entries: readonly UsedUnit[]): ShoppingConversionDefaults {
	return Object.fromEntries(
		entries.map(({ name, unitLabel, usedAt }, index) => [
			`memory-${index}`,
			{
				nameKey: key(name),
				unitLabel,
				usedAt,
				inventoryConversion: {
					inputUnitCode: unitLabel,
					stockUnitCode: "count",
					stockUnitLabel: "個",
					stockQuantityPerInputUnit: 1,
					trackingMode: "estimated",
				},
			},
		]),
	);
}

const kgPreferred = (unit: string) => (unit === "g" ? "kg" : unit);

// アプリ（Kotlin）も、同じデータで確かめる。
describe("listShoppingUnitChips（単位のチップの並び）", () => {
	it.each(unitChips)(
		"$title",
		({ itemName, itemMemories, conversionMemories, expected }) => {
			expect(
				listShoppingUnitChips({
					itemName,
					itemMemories: memories(itemMemories),
					conversionDefaults: conversions(conversionMemories),
				}),
			).toEqual(expected);
		},
	);

	it("重さ・体積のチップの文字は、その食材で最後に選んだ方（g か kg）", () => {
		expect(
			listShoppingUnitChips({
				itemName: "鶏もも肉",
				itemMemories: {},
				conversionDefaults: {},
				preferMeasureUnit: kgPreferred,
			}),
		).toEqual(["パック", "枚", "kg", "個", "本"]);
	});
});
