import { useCallback } from "react";
import type { IngredientDictionary } from "#/features/ingredients/domain/ingredient-dictionary";
import type { InventoryPurchaseOwnerScope } from "../application/inventory-purchase-outbox";
import {
	findInventoryItemByName,
	type IngredientExpiryDefaults,
} from "../domain/build-expiry-prefill";
import { useCachedInventoryItems } from "./use-cached-inventory-items";

// ユーザーが決めた、食材ごとの期限の種類・保存方法を、保存済みの在庫（ブラウザのキャッシュ）から探す関数を返す。
// ログインしていない、または、まだ在庫を読み込んでいないときは、見つからない（null）。
export function useIngredientExpiryDefaults(
	ownerScope: InventoryPurchaseOwnerScope | null,
	// ユーザーの食材辞書（自分で足した呼び名でも、同じ食材の初期値を使う）。
	dictionary?: IngredientDictionary,
): (ingredientName: string) => IngredientExpiryDefaults | null {
	const items = useCachedInventoryItems(ownerScope);

	return useCallback(
		(ingredientName: string) => {
			const item = findInventoryItemByName(items, ingredientName, dictionary);

			if (!item || (!item.defaultExpiryKind && !item.defaultStorage)) {
				return null;
			}

			return {
				expiryKind: item.defaultExpiryKind,
				storage: item.defaultStorage,
			};
		},
		[items, dictionary],
	);
}
