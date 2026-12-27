import { describe, expect, it } from "vitest";
import { rememberedChoices } from "../../../../shared-data/test-cases/inventory-conversion.json";
import { toConversionDefaultKey } from "./shopping-conversion-default";
import {
	listRememberedShoppingChoices,
	toShoppingItemMemory,
} from "./shopping-item-memory";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("listRememberedShoppingChoices", () => {
	it.each(rememberedChoices)(
		"$title",
		({ itemName, itemMemories, conversionMemories, expected }) => {
			const memories = Object.fromEntries(
				itemMemories.flatMap((item) => {
					const memory = toShoppingItemMemory(
						{ ...item, categoryId: "meat", categoryAssignment: "manual" },
						10,
					);

					return memory ? [[memory.nameKey, memory]] : [];
				}),
			);
			const conversions = Object.fromEntries(
				conversionMemories.map(({ name, gramsPerUnit, ...rest }, index) => [
					`key-${index}`,
					{
						...rest,
						nameKey: toConversionDefaultKey(name) ?? "",
						inventoryConversion: {
							inputUnitCode: rest.unitLabel,
							stockUnitCode: "g" as const,
							stockUnitLabel: "g",
							stockQuantityPerInputUnit: gramsPerUnit,
							trackingMode: "estimated" as const,
						},
					},
				]),
			);

			expect(
				listRememberedShoppingChoices(itemName, memories, conversions).map(
					(choice) => choice.label,
				),
			).toEqual(expected);
		},
	);
});
