import { describe, expect, it, vi } from "vitest";
import { buildInventoryListItem } from "#/test/builders/build-inventory-list-item";
import { createRecipeEditorDocument } from "../domain/recipe-editor-document";
import {
	type PlanRecipeShoppingInput,
	planRecipeShopping,
	type RecipeShoppingPlan,
} from "./plan-recipe-shopping";

function recipe(publicId: string, ingredientText: string) {
	return {
		...createRecipeEditorDocument({
			name: publicId,
			ingredientText,
			instructionText: "",
		}),
		publicId,
		yieldText: "2人分",
		linkViews: [
			{ label: "たれ", target: { publicId: "sauce", name: "たれ" } },
			{ label: "消えた", target: null },
		],
	};
}

function plan(overrides: Partial<PlanRecipeShoppingInput>) {
	return planRecipeShopping({
		recipe: recipe("main", "卵 4個"),
		wantedYield: null,
		loadRecipe: vi.fn(async () => null),
		stockItems: [],
		dictionaryEntries: [],
		memoItems: [],
		usualAmounts: [],
		...overrides,
	});
}

function choiceOf(
	result: RecipeShoppingPlan,
	name: string,
	amountMode: string,
	duplicateMode: string,
) {
	const row = result.rows.find((candidate) => candidate.name === name);
	const choice = row?.choices.find(
		(candidate) =>
			candidate.amountMode === amountMode &&
			candidate.duplicateMode === duplicateMode,
	);

	if (!choice) {
		throw new Error(`${name}の結果がありません`);
	}

	return choice;
}

describe("planRecipeShopping", () => {
	it("見ている量で在庫と比べ、選び方ごとに、足す・変える・そのままを返す", async () => {
		const result = await plan({
			wantedYield: 4,
			stockItems: [buildInventoryListItem({ name: "卵", quantity: 6 })],
			memoItems: [
				{ id: "memo-1", name: "たまご", quantity: 1, unitLabel: "個" },
				{ id: "memo-2", name: "牛乳", quantity: 1, unitLabel: "本" },
			],
			usualAmounts: [{ nameKey: "卵", quantity: 1, unitLabel: "パック" }],
		});

		expect(result.notices).toEqual(["4人分の量で入れます（レシピは2人分）"]);
		expect(result.rows[0]?.notes[0]).toEqual({
			text: "あと 2個",
			isShort: true,
		});
		expect(result.rows[0]?.choices).toHaveLength(6);
		expect(choiceOf(result, "卵", "recipe", "max")).toMatchObject({
			action: "update",
			memoItemId: "memo-1",
			quantity: 2,
			isRecommended: true,
		});
		expect(choiceOf(result, "卵", "recipe", "sum").quantity).toBe(3);
		expect(choiceOf(result, "卵", "recipe", "skip").action).toBe("keep");
		// いつもの単位（パック）は、メモの「1個」と比べられない。
		expect(choiceOf(result, "卵", "usual", "max").action).toBe("keep");
	});

	it("リンク先の材料も入れ、作り置きがあれば使う。見つからないリンクは知らせる", async () => {
		const main = recipe("main", "[[たれ]] 2倍\n[[消えた]]");
		const loadRecipe = vi.fn(async () => recipe("sauce", "醤油 100ml"));
		const all = await plan({ recipe: main, loadRecipe });

		expect(all.rows).toMatchObject([
			{
				name: "醤油",
				amountText: "200ml",
				sectionTitle: "sauceの材料",
				isOutOfStock: true,
			},
		]);
		expect(all.problem).toContain("消えた");

		const withMade = await plan({
			recipe: main,
			loadRecipe,
			stockItems: [
				buildInventoryListItem({
					name: "たれ",
					quantity: 2,
					stockUnitLabel: "回分",
					sourceRecipePublicId: "sauce",
				}),
			],
		});

		expect(withMade.rows).toEqual([]);
		expect(withMade.notices).toHaveLength(1);
	});

	it("「この分量で作る」レシピは、レシピの量で比べる", async () => {
		const result = await plan({
			recipe: { ...recipe("main", "卵 4個"), scalable: false },
			wantedYield: 4,
		});

		expect(result.notices).toEqual([]);
		expect(choiceOf(result, "卵", "recipe", "max").quantity).toBe(4);
	});
});
