import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { useCallback } from "react";
import { pageTitle } from "#/config/app";
import { useIngredientDictionary } from "#/features/ingredients/hooks/use-ingredient-dictionary";
import { useOwnerScope } from "#/features/inventory/hooks/use-owner-scope";
import { loadOwnInventoryItems } from "#/features/inventory/infrastructure/load-own-inventory-items";
import { RecipeList } from "#/features/recipes/components/recipe-list";
import { RecipeRouteError } from "#/features/recipes/components/recipe-route-error";
import { RecipesFrame } from "#/features/recipes/components/recipes-frame";
import type { OwnRecipeSearch } from "#/features/recipes/domain/recipe-search-history";
import { useMakeableRecipes } from "#/features/recipes/hooks/use-makeable-recipes";
import { useRecipeSearchHistory } from "#/features/recipes/hooks/use-recipe-search-history";
import * as recipesApi from "#/features/recipes/infrastructure/recipes-api";

// 自分のレシピ。検索の条件は、個人用のタグを含むため URL に出さず、履歴（history state）に持つ。
// みんなのレシピは /recipes/public、つくった記録は /recipes/made。
export const Route = createFileRoute("/recipes/")({
	head: () => ({ meta: [{ title: pageTitle("レシピ") }] }),
	loader: () => recipesApi.listRecipes(),
	errorComponent: RecipeRouteError,
	component: OwnRecipesPage,
});

// リンク先が他の人のレシピのとき（画面の外に置く。いつも同じ関数）。
function loadViewableRecipe(publicId: string) {
	return recipesApi.getRecipe({ publicId });
}

function OwnRecipesPage() {
	const recipes = Route.useLoaderData();
	const navigate = useNavigate({ from: "/recipes/" });
	const history = useRecipeSearchHistory("/recipes");
	const { own } = history;
	const ownerScope = useOwnerScope();
	const dictionary = useIngredientDictionary(ownerScope);
	const loadStockItems = useCallback(
		() => loadOwnInventoryItems(ownerScope),
		[ownerScope],
	);
	const makeable = useMakeableRecipes({
		// 持ち主が分かるまでは、在庫を読めない。
		enabled: own.makeableOnly && ownerScope !== null,
		loadRecipes: recipesApi.listRecipeIngredientSources,
		loadStockItems,
		loadOtherRecipe: loadViewableRecipe,
		dictionary,
	});

	// 条件が変わるたびに、履歴を増やさず、いまの履歴の項目に書く（URL は変えない）。
	function saveOwnSearch(next: OwnRecipeSearch) {
		void navigate({ state: history.withOwnSearch(next), replace: true });
	}

	return (
		<RecipesFrame
			tab="mine"
			// みんなのレシピへ：最後に探した条件を URL に戻し、自分のレシピの条件は、履歴に引き継ぐ。
			onTabChange={(tab) => {
				if (tab === "mine") return;

				void navigate({
					to: "/recipes/public",
					search: {
						q: history.lastPublic?.query ?? "",
						tags: history.lastPublic?.tags ?? [],
					},
					state: true,
				});
			}}
			carryState={(prev) => prev}
		>
			<RecipeList
				recipes={recipes}
				query={own.query}
				onQueryChange={(query) => saveOwnSearch({ ...own, query })}
				tagFilters={own.tagFilters}
				onTagFiltersChange={(tagFilters) =>
					saveOwnSearch({ ...own, tagFilters })
				}
				restoreKey={history.restoreKey}
				isRestoring={history.isRestoring}
				makeableFilter={{
					active: own.makeableOnly,
					onActiveChange: (makeableOnly) =>
						saveOwnSearch({ ...own, makeableOnly }),
					makeable,
				}}
			/>
		</RecipesFrame>
	);
}
