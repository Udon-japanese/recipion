import type { RecipeShoppingRow } from "./plan-shopping-from-recipe";

// 在庫で作れるとき、そのしかた。stand-in は、冷凍野菜などの代わりの食材を使えば作れる。
export type MakeableKind = "stock" | "stand-in";

// stand-in のレシピに付ける印。
export const standInLabel = "冷凍で代用";

/**
 * 在庫で作れるか（作れなければ null）。判定は、買い物メモへ入れるときと同じ（planShoppingFromRecipe）。
 * - どの材料も、在庫で足りているか、「管理しない」材料なら、作れる。
 * - 代わりの食材で足りる材料があれば stand-in。自動で使うものに加え、使うかを本人が選ぶもの
 *   （形の決まった冷凍、設定で毎回選ぶもの）も、足りるなら数える（一覧では、選ぶ場面がないため、印を付けて出す）。
 * - 在庫で足りたものが1つもない（材料がない、「管理しない」材料だけ）なら、作れるとはしない。
 *   リンク先の作り置きを在庫から使う分（usesMadeStock）は、在庫で足りたものに数える。
 */
export function judgeMakeable(
	rows: readonly Pick<RecipeShoppingRow, "stock">[],
	usesMadeStock = false,
): MakeableKind | null {
	let usesStandIn = false;

	for (const { stock } of rows) {
		if (stock.kind === "unmanaged") {
			continue;
		}

		if (stock.kind !== "judged") {
			return null;
		}

		if (stock.judgment.status === "enough") {
			usesStandIn ||= stock.standInName !== undefined;
		} else if ((stock.askStandIns?.length ?? 0) > 0) {
			usesStandIn = true;
		} else {
			return null;
		}
	}

	if (!usesMadeStock && !rows.some((row) => row.stock.kind === "judged")) {
		return null;
	}

	return usesStandIn ? "stand-in" : "stock";
}
