import * as v from "valibot";
import { describe, expect, it } from "vitest";
import { inventoryUnitCodeSchema } from "#/features/inventory/domain/inventory-unit";
import { buildShoppingItem } from "#/test/builders/build-shopping-item";
import { stockUnitMismatch } from "../../../../shared-data/test-cases/inventory-purchase.json";
import { inventoryConversionSchema } from "./shopping-item";
import { findUnconvertibleStockUnit } from "./stock-unit-mismatch";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("findUnconvertibleStockUnit", () => {
	it.each(stockUnitMismatch)(
		"$title → $expected",
		({ name, quantity, unitLabel, conversion, stock, expected }) => {
			expect(
				findUnconvertibleStockUnit(
					buildShoppingItem({
						name,
						quantity,
						unitLabel,
						inventoryConversion:
							conversion && v.parse(inventoryConversionSchema, conversion),
					}),
					[
						{
							name: stock.name,
							quantity: stock.quantity,
							stockUnitCode: v.parse(
								inventoryUnitCodeSchema,
								stock.stockUnitCode,
							),
							stockUnitLabel: stock.stockUnitLabel,
							trackingMode:
								stock.trackingMode === "presence" ? "presence" : "estimated",
							sourceRecipePublicId: stock.isDish ? "recipe" : undefined,
						},
					],
				)?.stockUnitLabel ?? null,
			).toBe(expected);
		},
	);
});
