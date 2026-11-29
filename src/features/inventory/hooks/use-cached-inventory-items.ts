import { useEffect, useState } from "react";
import type { InventoryPurchaseOwnerScope } from "../application/inventory-purchase-outbox";
import type { InventoryListItem } from "../application/inventory-query-repository";
import { createDexieInventoryCacheRepository } from "../infrastructure/dexie-inventory-cache-repository";

// 保存済みの在庫（ブラウザのキャッシュ）。ログインしていない、または、まだ在庫を読み込んでいないときは、空。
export function useCachedInventoryItems(
	ownerScope: InventoryPurchaseOwnerScope | null,
): readonly InventoryListItem[] {
	const [items, setItems] = useState<readonly InventoryListItem[]>([]);

	useEffect(() => {
		if (!ownerScope || ownerScope === "guest") {
			setItems([]);

			return;
		}

		let isActive = true;

		createDexieInventoryCacheRepository()
			.find(ownerScope)
			.then((snapshot) => {
				if (isActive) {
					setItems(snapshot?.items ?? []);
				}
			})
			.catch(() => {
				// キャッシュが読めなくても、在庫なしとして動く。
			});

		return () => {
			isActive = false;
		};
	}, [ownerScope]);

	return items;
}
