import quantityData from "../../../../shared-data/quantity.json";

// 在庫の単位の、標準の呼び名（個数は「個」）。
export function getDefaultStockUnitLabel(
	stockUnitCode: "count" | "g" | "ml",
): string {
	return quantityData.defaultStockUnitLabels[stockUnitCode];
}
