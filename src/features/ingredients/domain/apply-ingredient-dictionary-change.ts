import type { IngredientDictionaryEntry } from "./ingredient-dictionary";
import { normalizeIngredientName } from "./normalize-ingredient-name";

// 設定の「材料と呼び名」で、サーバーの返事を待たずに見せる変更。
export type IngredientDictionaryChange =
	| { kind: "create"; name: string }
	| { kind: "rename"; ingredientId: string; name: string }
	| { kind: "add-alias"; ingredientId: string; alias: string }
	| { kind: "remove-alias"; ingredientId: string; alias: string }
	| { kind: "set-unmanaged"; ingredientId: string; unmanaged: boolean }
	| { kind: "remove"; ingredientId: string };

// 送る前の変更を、手元の一覧に当てる。材料の追加は、ID をサーバーが決めるので、返事が届くまで一覧に出さない。
export function applyIngredientDictionaryChange(
	entries: readonly IngredientDictionaryEntry[],
	change: IngredientDictionaryChange,
): IngredientDictionaryEntry[] {
	if (change.kind === "create") {
		return [...entries];
	}

	if (change.kind === "remove") {
		return entries.filter((entry) => entry.id !== change.ingredientId);
	}

	return entries.map((entry) => {
		if (entry.id !== change.ingredientId) {
			return entry;
		}

		switch (change.kind) {
			case "rename":
				return { ...entry, name: change.name.trim() };
			case "add-alias":
				return { ...entry, aliases: [...entry.aliases, change.alias.trim()] };
			case "remove-alias": {
				const key = normalizeIngredientName(change.alias);

				return {
					...entry,
					aliases: entry.aliases.filter(
						(alias) => normalizeIngredientName(alias) !== key,
					),
				};
			}
			default:
				return { ...entry, unmanaged: change.unmanaged };
		}
	});
}
