import { useEffect, useState } from "react";
import type { IngredientDictionary } from "#/features/ingredients/domain/ingredient-dictionary";
import type { InventoryListItem } from "#/features/inventory/application/inventory-query-repository";
import { useStorageItem } from "#/local-storage/use-storage-item";
import { findMakeableRecipes } from "../application/find-makeable-recipes";
import type { RecipeIngredientSource } from "../application/recipe-repository";
import type { MakeableKind } from "../domain/can-make-with-stock";
import { standInModeItem } from "../infrastructure/stand-in-mode-storage";

export type MakeableRecipes =
	| { status: "loading" }
	| { status: "ready"; kinds: ReadonlyMap<string, MakeableKind> }
	| { status: "error" };

type Loaded = {
	recipes: RecipeIngredientSource[];
	stockItems: InventoryListItem[];
};

type UseMakeableRecipesOptions = {
	// true の間だけ読む。true になるたびに、その時点の在庫とレシピを読み直す。
	enabled: boolean;
	loadRecipes: () => Promise<RecipeIngredientSource[]>;
	loadStockItems: () => Promise<InventoryListItem[]>;
	loadOtherRecipe: (publicId: string) => Promise<RecipeIngredientSource | null>;
	dictionary?: IngredientDictionary;
};

// 在庫で作れる自分のレシピ（一覧の絞り込み）。enabled が false の間は、loading のまま読まない。
export function useMakeableRecipes({
	enabled,
	loadRecipes,
	loadStockItems,
	loadOtherRecipe,
	dictionary,
}: UseMakeableRecipesOptions): MakeableRecipes {
	const [standInMode] = useStorageItem(standInModeItem);
	const [loaded, setLoaded] = useState<Loaded | "error" | null>(null);
	const [result, setResult] = useState<MakeableRecipes>({
		status: "loading",
	});

	useEffect(() => {
		setLoaded(null);
		setResult({ status: "loading" });

		if (!enabled) {
			return;
		}

		let isActive = true;

		Promise.all([loadRecipes(), loadStockItems()])
			.then(([recipes, stockItems]) => {
				if (isActive) setLoaded({ recipes, stockItems });
			})
			.catch(() => {
				if (isActive) setLoaded("error");
			});

		return () => {
			isActive = false;
		};
	}, [enabled, loadRecipes, loadStockItems]);

	// 辞書・代わりの食材の設定があとから変わっても、読み直さずに、判定だけやり直す。
	useEffect(() => {
		if (loaded === null) {
			return;
		}

		if (loaded === "error") {
			setResult({ status: "error" });

			return;
		}

		let isActive = true;

		findMakeableRecipes({
			...loaded,
			loadOtherRecipe,
			standInMode,
			dictionary,
		})
			.then((kinds) => {
				if (isActive) setResult({ status: "ready", kinds });
			})
			.catch(() => {
				if (isActive) setResult({ status: "error" });
			});

		return () => {
			isActive = false;
		};
	}, [loaded, loadOtherRecipe, standInMode, dictionary]);

	return result;
}
