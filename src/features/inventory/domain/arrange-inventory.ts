import type { InventoryFridgeZone, InventoryTile } from "./inventory-fridge";
import {
	compareTilesFor,
	type InventoryGroup,
	type InventoryGroupBy,
	inventoryGroupOf,
	listInventoryGroups,
	pickUseSoonTiles,
} from "./inventory-grouping";
import { matchesInventorySearch } from "./inventory-search";

export type InventoryArrangement = {
	// 「早めに使う」に出すもの。
	useSoon: InventoryTile[];
	// 見出しごとの行（空の見出しは、出さない）。
	sections: (InventoryGroup & { tiles: InventoryTile[] })[];
};

// 在庫の一覧を、検索の言葉で絞り、まとめ方ごとの見出しに分ける。
export function arrangeInventory(
	zones: readonly InventoryFridgeZone[],
	{ query, by, today }: { query: string; by: InventoryGroupBy; today: string },
): InventoryArrangement {
	const tiles = zones.flatMap((zone) => zone.tiles);
	const searched = tiles.filter((tile) => matchesInventorySearch(tile, query));
	// 場所は、渡された並びのまま（画面を開いたときに決めた並びを、保つため）。ほかは、まとめ方の並び。
	const sorted =
		by === "zone" ? searched : [...searched].sort(compareTilesFor(by));

	return {
		// 期限でまとめているときと、探しているときは、出さない（同じものが、すぐ下に並ぶ）。
		useSoon:
			by === "expiry" || query.trim() !== "" ? [] : pickUseSoonTiles(tiles),
		sections: listInventoryGroups(by)
			.map((group) => ({
				...group,
				tiles: sorted.filter(
					(tile) => inventoryGroupOf(tile, by, today) === group.id,
				),
			}))
			.filter((section) => section.tiles.length > 0),
	};
}
