import type { RecipeShoppingRow } from "./plan-shopping-from-recipe";

/**
 * 在庫で作れるか。判定は、買い物メモへ入れるときと同じ（planShoppingFromRecipe）。
 * - どの材料も、在庫（または代わりの食材）で足りているか、「管理しない」材料なら、作れる。
 * - 在庫で足りたものが1つもない（材料がない、「管理しない」材料だけ）なら、作れるとはしない。
 *   リンク先の作り置きを在庫から使う分（usesMadeStock）は、在庫で足りたものに数える。
 */
export function canMakeWithStock(
	rows: readonly Pick<RecipeShoppingRow, "stock">[],
	usesMadeStock = false,
): boolean {
	return (
		(usesMadeStock || rows.some((row) => row.stock.kind === "judged")) &&
		rows.every(
			(row) =>
				row.stock.kind === "unmanaged" ||
				(row.stock.kind === "judged" && row.stock.judgment.status === "enough"),
		)
	);
}
