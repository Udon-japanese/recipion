import type { IngredientPurchasePreset } from "#/features/ingredients/domain/ingredient-catalog";
import { toBaseMeasureAmount } from "#/features/quantity/domain/measure-units";
import { formatQuantityInput } from "#/features/quantity/domain/quantity-buttons";
import { isSameStockUnit, type StockUnit } from "./inventory-unit";

/**
 * 在庫に追加するときの「よく使う数量」。quantityText は、数量の欄に入れる文字（欄の単位が kg なら、kg の数）。
 * 在庫の単位と違う数量（在庫が枚のときの 300g など）は、欄に入れると別の量になるので、出さない。
 */
export function listRegistrationPresets(
	presets: readonly IngredientPurchasePreset[],
	stockUnit: StockUnit,
	inputUnitLabel: string,
): { label: string; quantityText: string }[] {
	const perInputUnit = toBaseMeasureAmount({
		quantity: 1,
		unitLabel: inputUnitLabel,
	}).quantity;

	return presets
		.filter((preset) => isSameStockUnit(preset.inventoryConversion, stockUnit))
		.map(({ label, quantity, inventoryConversion }) => ({
			label,
			quantityText: formatQuantityInput(
				(quantity * inventoryConversion.stockQuantityPerInputUnit) /
					perInputUnit,
			),
		}));
}
