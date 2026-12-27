import { convertToStockQuantity } from "#/features/ingredients/domain/convert-to-stock-quantity";
import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import type { StockUnitOption } from "#/features/ingredients/domain/list-stock-unit-options";
import { formatQuantity } from "#/features/quantity/domain/format-quantity";

/**
 * 在庫の単位を変えるときに、入力欄に入れておく目安（いまの量を、新しい単位に換算したもの）。換算できなければ空。
 * g・ml は丸める（個数は、分数のまま。入力欄で編集できるように、桁区切りは付けない）。
 */
export function estimateStockUnitQuantity(
	ingredientName: string,
	quantity: number,
	from: StockUnitOption,
	to: StockUnitOption,
): string {
	const converted = convertToStockQuantity(
		{
			quantity,
			unitLabel:
				from.stockUnitCode === "count"
					? from.stockUnitLabel
					: from.stockUnitCode,
			stockUnitCode: to.stockUnitCode,
			stockUnitLabel: to.stockUnitLabel,
		},
		findIngredientCatalogEntry(ingredientName),
	);

	if (converted === null) {
		return "";
	}

	const isCount = to.stockUnitCode === "count";
	const rounded = isCount
		? converted
		: converted >= 10
			? Math.round(converted)
			: Math.round(converted * 10) / 10;

	return formatQuantity(rounded, { grouping: false, allowFractions: isCount });
}
