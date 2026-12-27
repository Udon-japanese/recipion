import {
	type InventoryPurchaseOwnerScope,
	userIdOfOwnerScope,
} from "../application/inventory-purchase-outbox";
import type { InventoryListItem } from "../application/inventory-query-repository";
import { loadInventoryItemsWithCache } from "../application/load-inventory-items-with-cache";
import { createDexieInventoryCacheRepository } from "./dexie-inventory-cache-repository";
import * as inventoryApi from "./inventory-api";

// 自分の在庫の一覧（呼ぶたびに、その時点の在庫を取る。通信できなければ、保存済みの一覧）。
export async function loadOwnInventoryItems(
	ownerScope: InventoryPurchaseOwnerScope | null,
): Promise<InventoryListItem[]> {
	if (!ownerScope || ownerScope === "guest") {
		throw new Error("在庫を取得できるユーザーではありません");
	}

	const result = await loadInventoryItemsWithCache(
		ownerScope,
		() =>
			inventoryApi.listInventoryItems({
				expectedUserId: userIdOfOwnerScope(ownerScope),
			}),
		createDexieInventoryCacheRepository(),
	);

	return result.items;
}
