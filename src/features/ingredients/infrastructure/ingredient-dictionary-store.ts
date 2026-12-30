import type { IngredientDictionaryStore } from "../hooks/use-editable-ingredient-dictionary";
import { createDexieIngredientDictionaryCache } from "./dexie-ingredient-dictionary-cache";
import * as ingredientDictionaryApi from "./ingredient-dictionary-api";

// 設定の画面で使う、自分の材料の読み書き。サーバーから読むたびに、端末の控えも新しくする。
export function createIngredientDictionaryStore(
	userId: string,
): IngredientDictionaryStore {
	const cache = createDexieIngredientDictionaryCache();
	const ownerScope = `user:${userId}` as const;

	return {
		loadCached: async () => (await cache.find(ownerScope))?.entries,
		loadRemote: async () => {
			const entries = await ingredientDictionaryApi.listIngredientDictionary({
				expectedUserId: userId,
			});

			// 控えに書けなくても、読めた一覧は使う。
			await cache.save(ownerScope, entries).catch(() => {});

			return entries;
		},
		send: (command) =>
			ingredientDictionaryApi.manageIngredientDictionary({
				expectedUserId: userId,
				command,
			}),
	};
}
