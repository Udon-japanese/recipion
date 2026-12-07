import { describe, expect, it, vi } from "vitest";
import { createIngredientDictionary } from "#/features/ingredients/domain/ingredient-dictionary";
import type { InventoryListItem } from "#/features/inventory/application/inventory-query-repository";
import type { InventoryTrackingMode } from "#/features/inventory/domain/inventory-tracking-mode";
import type { MakeableKind } from "../domain/can-make-with-stock";
import type { StandInMode } from "../domain/find-stand-ins";
import { parseRecipeIngredients } from "../domain/parse-recipe-ingredients";
import type { RecipeLinkView } from "../domain/recipe-links";
import { findMakeableRecipes } from "./find-makeable-recipes";
import type { RecipeIngredientSource } from "./recipe-repository";

function recipe(
	publicId: string,
	ingredientsText: string,
	linkViews: RecipeLinkView[] = [],
): RecipeIngredientSource {
	return {
		publicId,
		name: publicId,
		yieldText: "2人分",
		scalable: true,
		ingredients: parseRecipeIngredients(ingredientsText).flatMap(
			(node, index) =>
				node.type === "ingredient"
					? [{ ...node, id: `${publicId}-${index}` }]
					: [],
		),
		linkViews,
	};
}

function stock(
	name: string,
	quantity: number,
	stockUnitLabel = "個",
	options: {
		trackingMode?: InventoryTrackingMode;
		sourceRecipePublicId?: string;
	} = {},
): InventoryListItem {
	return {
		inventoryItemId: `item-${name}`,
		ingredientId: `ingredient-${name}`,
		name,
		displayName: null,
		art: null,
		categoryId: null,
		quantity,
		lots: [],
		stockUnitCode: stockUnitLabel === "g" ? "g" : "count",
		stockUnitLabel,
		trackingMode: options.trackingMode ?? "estimated",
		defaultExpiryKind: null,
		defaultStorage: null,
		...(options.sourceRecipePublicId
			? { sourceRecipePublicId: options.sourceRecipePublicId }
			: {}),
		updatedAt: "2026-12-07T00:00:00.000Z",
	};
}

const link = (label: string, publicId: string): RecipeLinkView => ({
	label,
	target: { publicId, name: label },
});

const dictionary = createIngredientDictionary([
	{
		id: "water",
		name: "水",
		aliases: [],
		hasInventory: false,
		unmanaged: true,
	},
]);

const dressing = recipe("dressing", "酢 大さじ2");

describe("findMakeableRecipes", () => {
	it.each<{
		title: string;
		recipes: RecipeIngredientSource[];
		stockItems: InventoryListItem[];
		standInMode?: StandInMode;
		expected: Record<string, MakeableKind>;
	}>([
		{
			title: "すべての材料が足りていれば、作れる",
			recipes: [recipe("r", "じゃがいも 2個\n玉ねぎ 1個")],
			stockItems: [stock("じゃがいも", 3), stock("玉ねぎ", 1)],
			expected: { r: "stock" },
		},
		{
			title: "数量が足りない材料があれば、作れない",
			recipes: [recipe("r", "じゃがいも 2個")],
			stockItems: [stock("じゃがいも", 1)],
			expected: {},
		},
		{
			title:
				"「少々」の材料も、在庫に登録がなければ、作れない（買い物メモへ入れるときと同じ）",
			recipes: [recipe("r", "じゃがいも 2個\n塩 少々")],
			stockItems: [stock("じゃがいも", 2)],
			expected: {},
		},
		{
			title: "有無だけで管理している材料は、あれば足りる",
			recipes: [recipe("r", "じゃがいも 2個\n塩 少々")],
			stockItems: [
				stock("じゃがいも", 2),
				stock("塩", 1, "個", { trackingMode: "presence" }),
			],
			expected: { r: "stock" },
		},
		{
			title: "「管理しない」材料は、在庫がなくても作れる",
			recipes: [recipe("r", "じゃがいも 2個\n水 200ml")],
			stockItems: [stock("じゃがいも", 2)],
			expected: { r: "stock" },
		},
		{
			title: "「管理しない」材料だけ、材料なしのレシピは、作れるとしない",
			recipes: [recipe("water", "水 200ml"), recipe("empty", "")],
			stockItems: [],
			expected: {},
		},
		{
			title: "自分のレシピへのリンクは、リンク先の材料で判定する",
			recipes: [
				recipe("salad", "[[ドレッシング]]", [link("ドレッシング", "dressing")]),
				dressing,
			],
			stockItems: [stock("酢", 100, "ml")],
			expected: { salad: "stock", dressing: "stock" },
		},
		{
			title: "リンク先の作り置きが在庫にあれば、リンク先の材料はなくてもよい",
			recipes: [
				recipe("salad", "[[ドレッシング]]", [link("ドレッシング", "dressing")]),
				dressing,
			],
			stockItems: [
				stock("ドレッシング", 1, "回分", { sourceRecipePublicId: "dressing" }),
			],
			expected: { salad: "stock" },
		},
		{
			title: "リンク先が見つからないレシピは、作れるとしない",
			recipes: [
				recipe("salad", "[[消えたレシピ]]\nじゃがいも 1個", [
					{ label: "消えたレシピ", target: null },
				]),
			],
			stockItems: [stock("じゃがいも", 1)],
			expected: {},
		},
		{
			title: "形が自由な冷凍で足りれば、冷凍で代用して作れる",
			recipes: [recipe("r", "ブロッコリー 300g")],
			stockItems: [stock("冷凍ブロッコリー", 500, "g")],
			expected: { r: "stand-in" },
		},
		{
			title:
				"形が決まった冷凍（本人が選ぶもの）でも、足りれば、冷凍で代用して作れる",
			recipes: [recipe("r", "玉ねぎ 300g")],
			stockItems: [stock("冷凍玉ねぎ(みじん切り)", 500, "g")],
			expected: { r: "stand-in" },
		},
		{
			title: "冷凍で足りない量なら、作れない",
			recipes: [recipe("r", "玉ねぎ 300g")],
			stockItems: [stock("冷凍玉ねぎ(みじん切り)", 100, "g")],
			expected: {},
		},
		{
			title: "代わりに使わない設定なら、冷凍は数えない",
			recipes: [recipe("r", "玉ねぎ 300g")],
			stockItems: [stock("冷凍玉ねぎ(みじん切り)", 500, "g")],
			standInMode: "off",
			expected: {},
		},
	])("$title", async ({ recipes, stockItems, standInMode, expected }) => {
		const makeable = await findMakeableRecipes({
			recipes,
			stockItems,
			loadOtherRecipe: async () => null,
			standInMode,
			dictionary,
		});

		expect(Object.fromEntries(makeable)).toEqual(expected);
	});

	it("他の人のレシピへのリンクは、リンク先を1回だけ読んで判定する", async () => {
		const loadOtherRecipe = vi.fn(async () => dressing);

		const makeable = await findMakeableRecipes({
			recipes: [
				recipe("a", "[[ドレッシング]]", [link("ドレッシング", "other")]),
				recipe("b", "[[ドレッシング]]", [link("ドレッシング", "other")]),
			],
			stockItems: [stock("酢", 100, "ml")],
			loadOtherRecipe,
		});

		expect(Object.fromEntries(makeable)).toEqual({ a: "stock", b: "stock" });
		expect(loadOtherRecipe).toHaveBeenCalledTimes(1);
		expect(loadOtherRecipe).toHaveBeenCalledWith("other");
	});
});
