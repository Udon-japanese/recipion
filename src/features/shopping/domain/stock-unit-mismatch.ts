import type { InventoryListItem } from "#/features/inventory/application/inventory-query-repository";
import { findInventoryItemByName } from "#/features/inventory/domain/build-expiry-prefill";
import type { StockUnit } from "#/features/inventory/domain/inventory-unit";
import { toPurchaseStockQuantity } from "#/features/inventory/domain/purchase-stock-quantity";
import { resolveInventoryConversion } from "./infer-inventory-conversion";
import type {
	ShoppingItem,
	ShoppingItemInventoryConversion,
} from "./shopping-item";

type StockedInventoryItem = Pick<
	InventoryListItem,
	| "name"
	| "sourceRecipePublicId"
	| "quantity"
	| "stockUnitCode"
	| "stockUnitLabel"
	| "trackingMode"
>;

// 在庫に量が残っている（量を数える）食材の、在庫の単位。空の在庫は、買った単位に変わる（サーバー）ので、なし。
export function findStockedUnit(
	item: Pick<ShoppingItem, "name">,
	inventoryItems: readonly StockedInventoryItem[],
): StockUnit | null {
	const stocked = findInventoryItemByName(inventoryItems, item.name);

	return stocked && stocked.trackingMode !== "presence" && stocked.quantity > 0
		? {
				stockUnitCode: stocked.stockUnitCode,
				stockUnitLabel: stocked.stockUnitLabel,
			}
		: null;
}

// 換算のままでは、残っている在庫の単位に直せないとき、その在庫の単位（直せる・換算がない・在庫がないときは null）。
// 購入確定の前に、在庫の単位で量を聞くために使う（聞かないと、サーバーで在庫に入れられない）。
export function findUnconvertibleStockUnit(
	item: Pick<
		ShoppingItem,
		"name" | "quantity" | "unitLabel" | "inventoryConversion"
	>,
	inventoryItems: readonly StockedInventoryItem[],
	conversion: ShoppingItemInventoryConversion | null = resolveInventoryConversion(
		item,
	),
): StockUnit | null {
	const stockUnit = findStockedUnit(item, inventoryItems);

	if (!stockUnit || !conversion) {
		return null;
	}

	const quantity = toPurchaseStockQuantity(
		{
			ingredientName: item.name,
			inputQuantity: item.quantity,
			inputUnitCode: conversion.inputUnitCode,
			stockQuantityPerInputUnit: conversion.stockQuantityPerInputUnit,
			stockUnitCode: conversion.stockUnitCode,
			stockUnitLabel: conversion.stockUnitLabel,
		},
		{ ...stockUnit, trackingMode: "estimated" },
	);

	return quantity === null ? stockUnit : null;
}
