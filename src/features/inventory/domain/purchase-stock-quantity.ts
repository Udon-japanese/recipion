import { convertToStockQuantity } from "#/features/ingredients/domain/convert-to-stock-quantity";
import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import type { InventoryTrackingMode } from "./apply-inventory-adjustment";
import { type InventoryLotPurchaseUnit, toPurchaseUnit } from "./inventory-lot";
import { isSameStockUnit, type StockUnit } from "./inventory-unit";

export type PurchaseStockQuantity = {
	inputQuantity: number;
	inputUnitCode: string;
	stockQuantityPerInputUnit: number;
	// ロットに残す換算。
	purchaseUnit: InventoryLotPurchaseUnit | null;
};

// 買い物メモの換算で買った量（stockUnitCode・stockUnitLabel は、買い物メモの換算の単位）。
export type PurchaseAmount = StockUnit & {
	ingredientName: string;
	inputQuantity: number;
	inputUnitCode: string;
	stockQuantityPerInputUnit: number;
};

/**
 * 買った量を、在庫の単位で足す形にする。在庫の単位に換算できなければ null。
 * 在庫の単位が、買い物メモの換算の単位と違うとき（在庫の単位を変えた、先に別の単位で登録した、など）は、在庫の単位へ換算する。
 */
export function toPurchaseStockQuantity(
	input: PurchaseAmount,
	resolved: StockUnit & { trackingMode: InventoryTrackingMode },
): PurchaseStockQuantity | null {
	// 買い物メモの換算での、1単位あたりの量の単位（g・ml・個数の呼び名）。
	const quantityUnitLabel = input.stockUnitLabel;
	const asIs = {
		inputQuantity: input.inputQuantity,
		inputUnitCode: input.inputUnitCode,
		stockQuantityPerInputUnit: input.stockQuantityPerInputUnit,
		purchaseUnit: toPurchaseUnit({
			inputUnitCode: input.inputUnitCode,
			quantity: input.stockQuantityPerInputUnit,
			quantityUnitLabel,
		}),
	};

	// 有無だけの食材は、量を使わない。
	if (resolved.trackingMode === "presence") {
		return { ...asIs, purchaseUnit: null };
	}

	if (isSameStockUnit(resolved, input)) {
		return asIs;
	}

	// 在庫の単位が個数で、その単位で買ったとき：買った数のまま足し（重さ・ほかの数え方から直さない）、1つあたりはロットの換算に残す。
	// - 1つあたりを g・ml で決めた（1個＝110g）。個数の単位（個・玉など）で買ったときも同じ。
	// - 1つあたりを別の数え方で決めた（在庫が袋で、1袋＝6枚）。在庫で決めた換算が、買い物メモの記憶になったもの。
	const isCountPurchase =
		input.stockUnitCode === "count"
			? input.inputUnitCode === resolved.stockUnitLabel
			: input.inputUnitCode === "count" ||
				input.inputUnitCode === resolved.stockUnitLabel;

	if (resolved.stockUnitCode === "count" && isCountPurchase) {
		return {
			inputQuantity: input.inputQuantity,
			inputUnitCode: resolved.stockUnitCode,
			stockQuantityPerInputUnit: 1,
			purchaseUnit: toPurchaseUnit({
				inputUnitCode:
					input.inputUnitCode === "count"
						? resolved.stockUnitLabel
						: input.inputUnitCode,
				quantity: input.stockQuantityPerInputUnit,
				quantityUnitLabel,
			}),
		};
	}

	// 買い物メモの換算での、在庫の単位の量（g / ml / 個数の呼び名つき）。
	const amount = input.inputQuantity * input.stockQuantityPerInputUnit;
	const converted = convertToStockQuantity(
		{
			quantity: amount,
			unitLabel:
				input.stockUnitCode === "count"
					? input.stockUnitLabel
					: input.stockUnitCode,
			stockUnitCode: resolved.stockUnitCode,
			stockUnitLabel: resolved.stockUnitLabel,
		},
		findIngredientCatalogEntry(input.ingredientName),
	);

	if (converted === null) {
		return null;
	}

	return {
		inputQuantity: converted,
		inputUnitCode: resolved.stockUnitCode,
		stockQuantityPerInputUnit: 1,
		purchaseUnit: null,
	};
}
