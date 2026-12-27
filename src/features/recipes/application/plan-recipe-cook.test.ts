import { describe, expect, it, vi } from "vitest";
import { buildInventoryListItem } from "#/test/builders/build-inventory-list-item";
import { createRecipeEditorDocument } from "../domain/recipe-editor-document";
import { planRecipeCookForClient } from "./plan-recipe-cook";

function recipe(publicId: string, ingredientText: string) {
	return {
		...createRecipeEditorDocument({
			name: publicId,
			ingredientText,
			instructionText: "",
		}),
		publicId,
		yieldText: "2人分",
		linkViews: [{ label: "たれ", target: { publicId: "sauce", name: "たれ" } }],
	};
}

function stock(name: string, quantity: number, sourceRecipePublicId?: string) {
	return buildInventoryListItem({
		inventoryItemId: `inv-${name}`,
		name,
		quantity,
		...(sourceRecipePublicId
			? { sourceRecipePublicId, stockUnitLabel: "回分" }
			: {}),
	});
}

function plan(
	ingredientText: string,
	overrides: Partial<Parameters<typeof planRecipeCookForClient>[0]> = {},
) {
	return planRecipeCookForClient({
		recipe: recipe("main", ingredientText),
		wantedYield: null,
		loadRecipe: vi.fn(async () => recipe("sauce", "卵 1個")),
		stockItems: [],
		dictionaryEntries: [],
		usesMadeStock: true,
		...overrides,
	});
}

describe("planRecipeCookForClient", () => {
	it("見ている量で、引く分・足りない分・引かない材料を分け、引く先の在庫だけを返す", async () => {
		const result = await plan("卵 4個\n玉ねぎ 1個\n砂糖 少々\n豆腐 1丁", {
			wantedYield: 4,
			stockItems: [stock("卵", 3), stock("玉ねぎ", 9), stock("牛乳", 1)],
		});

		expect(result).toMatchObject({ yieldText: "4人分", batches: 2 });
		expect(
			result.rows.map(({ name, deduction }) => [name, deduction.quantity]),
		).toEqual([
			["卵", 3],
			["玉ねぎ", 2],
		]);
		expect(result.rows[0]?.deduction).toMatchObject({
			inventoryItemId: "inv-卵",
			amountText: "3個",
			note: "在庫が足りず、ある分だけ（必要な量は8個）",
		});
		expect(result.skipped.map((group) => group.names)).toEqual([
			["豆腐"],
			["砂糖"],
		]);
		expect(result.stockItems.map((item) => item.name)).toEqual([
			"卵",
			"玉ねぎ",
		]);
	});

	it.each([
		{ usesMadeStock: true, target: "inv-たれ" },
		{ usesMadeStock: false, target: "inv-卵" },
	])(
		"作り置きを使うか（$usesMadeStock）で、引く先が変わる",
		async ({ usesMadeStock, target }) => {
			const result = await plan("[[たれ]]", {
				usesMadeStock,
				stockItems: [stock("たれ", 1, "sauce"), stock("卵", 3)],
			});

			expect(result.rows.map((row) => row.deduction.inventoryItemId)).toEqual([
				target,
			]);
		},
	);
});
