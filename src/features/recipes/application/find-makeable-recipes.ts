import type { IngredientDictionary } from "#/features/ingredients/domain/ingredient-dictionary";
import type { InventoryListItem } from "#/features/inventory/application/inventory-query-repository";
import {
	judgeMakeable,
	type MakeableKind,
} from "../domain/can-make-with-stock";
import type { StandInMode } from "../domain/find-stand-ins";
import {
	findMissingIngredientLinks,
	resolveIngredientLinks,
} from "../domain/link-ingredient-needs";
import { collectMadeRecipeStock } from "../domain/made-recipe-stock";
import { collectRecipeNeeds } from "../domain/merge-recipe-needs";
import {
	flattenRecipeIngredients,
	planShoppingFromRecipe,
} from "../domain/plan-shopping-from-recipe";
import { loadLinkedShoppingSections } from "./load-linked-shopping-sections";
import type { RecipeIngredientSource } from "./recipe-repository";

type FindMakeableRecipesInput = {
	// 自分のレシピすべて（材料とリンク）。
	recipes: readonly RecipeIngredientSource[];
	stockItems: readonly InventoryListItem[];
	// 自分のレシピにない、リンク先のレシピ（他の人のレシピ）を読む。
	loadOtherRecipe: (publicId: string) => Promise<RecipeIngredientSource | null>;
	standInMode?: StandInMode;
	dictionary?: IngredientDictionary;
};

/**
 * 在庫で作れるレシピ（publicId → 作れるしかた）。量は、レシピに書いた量（人数は掛けない）。
 * リンクした材料は、買い物メモへ入れるときと同じく、作り置きの在庫を先に使い、足りない分はリンク先の材料で判定する。
 * リンク先が見つからない・読めないレシピは、足りるか分からないので、作れるとはしない。
 */
export async function findMakeableRecipes({
	recipes,
	stockItems,
	loadOtherRecipe,
	standInMode,
	dictionary,
}: FindMakeableRecipesInput): Promise<Map<string, MakeableKind>> {
	const ownRecipes = new Map(
		recipes.map((recipe) => [recipe.publicId, recipe]),
	);
	// 他の人のレシピは、いくつのレシピからリンクされていても、1回だけ読む。
	const otherRecipes = new Map<
		string,
		Promise<RecipeIngredientSource | null>
	>();

	function loadRecipe(publicId: string) {
		const own = ownRecipes.get(publicId);

		if (own) {
			return Promise.resolve(own);
		}

		let loading = otherRecipes.get(publicId);

		if (!loading) {
			loading = loadOtherRecipe(publicId);
			otherRecipes.set(publicId, loading);
		}

		return loading;
	}

	const madeStock = collectMadeRecipeStock(stockItems);
	const makeable = new Map<string, MakeableKind>();

	for (const recipe of recipes) {
		const flattened = flattenRecipeIngredients(recipe.ingredients);

		if (findMissingIngredientLinks(flattened, recipe.linkViews).length > 0) {
			continue;
		}

		const resolvedNeeds = resolveIngredientLinks(flattened, recipe.linkViews);
		const linked = resolvedNeeds.some((need) => need.linkedRecipe)
			? await loadLinkedShoppingSections(resolvedNeeds, loadRecipe, madeStock)
			: null;

		if (
			linked &&
			(linked.failedNames.length > 0 || linked.missingNames.length > 0)
		) {
			continue;
		}

		const rows = planShoppingFromRecipe({
			needs: collectRecipeNeeds(
				resolvedNeeds,
				linked?.sections.flatMap((section) => section.needs) ?? [],
				1,
				dictionary,
			),
			stockItems,
			memoItems: [],
			duplicateMode: "skip",
			standInMode,
			dictionary,
		});

		const kind = judgeMakeable(rows, (linked?.madeUses.length ?? 0) > 0);

		if (kind) {
			makeable.set(recipe.publicId, kind);
		}
	}

	return makeable;
}
