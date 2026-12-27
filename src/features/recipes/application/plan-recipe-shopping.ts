import {
	createIngredientDictionary,
	type IngredientDictionaryEntry,
} from "#/features/ingredients/domain/ingredient-dictionary";
import { findInventoryItemByName } from "#/features/inventory/domain/build-expiry-prefill";
import {
	amountModeOptions,
	describeMadeUse,
	describeRecipeShoppingRow,
	duplicateModeOptions,
	isOutOfStock,
	type RecipeShoppingNote,
} from "../domain/describe-recipe-shopping-row";
import type { StandInMode } from "../domain/find-stand-ins";
import {
	findMissingIngredientLinks,
	resolveIngredientLinks,
} from "../domain/link-ingredient-needs";
import { collectMadeRecipeStock } from "../domain/made-recipe-stock";
import { collectRecipeNeeds } from "../domain/merge-recipe-needs";
import {
	type DuplicateMode,
	flattenRecipeIngredients,
	planShoppingFromRecipe,
	type RecipeShoppingMemoItem,
	type RecipeShoppingStockItem,
	type ShoppingAmountMode,
} from "../domain/plan-shopping-from-recipe";
import { describeShoppingAmount, ratioForYield } from "../domain/recipe-yield";
import {
	describeLinkedSectionProblems,
	loadLinkedShoppingSections,
} from "./load-linked-shopping-sections";
import type { RecipeIngredientSource } from "./recipe-repository";

// アプリが送る、メモの項目と、いつもの買い方の数の上限（shared-data/generated/recipe.json で、アプリにも渡す）。
export const recipeShoppingLimits = {
	maxMemoItems: 1000,
	maxUsualAmounts: 3000,
};

// 端末が送る、いつもの買い方（前回の数量・単位）。
export type UsualAmount = {
	nameKey: string;
	quantity: number;
	unitLabel: string | null;
};

export type PlanRecipeShoppingInput = {
	recipe: RecipeIngredientSource;
	// 見ているできあがりの数（null は、レシピの量）。
	wantedYield: number | null;
	loadRecipe: (publicId: string) => Promise<RecipeIngredientSource | null>;
	stockItems: readonly (RecipeShoppingStockItem & {
		inventoryItemId: string;
	})[];
	dictionaryEntries: readonly IngredientDictionaryEntry[];
	// 端末の買い物メモの、まだ買っていない項目（条件つきのメモの中は除く）。
	memoItems: readonly RecipeShoppingMemoItem[];
	usualAmounts: readonly UsualAmount[];
	standInMode?: StandInMode;
};

// 入れる量と、同じものがあるときの扱いを、この組で選んだときの結果。
export type RecipeShoppingChoice = {
	amountMode: ShoppingAmountMode;
	duplicateMode: DuplicateMode;
	action: "add" | "update" | "keep";
	// update で、数量を変えるメモの項目。
	memoItemId: string | null;
	// add は足す量、update は変えたあとの量。
	quantity: number;
	unitLabel: string | null;
	isRecommended: boolean;
	notes: RecipeShoppingNote[];
};

export type RecipeShoppingPlanRow = {
	id: string;
	name: string;
	amountText: string | null;
	// リンク先のレシピの材料のとき、そのまとまりの名前。
	sectionTitle: string | null;
	isOutOfStock: boolean;
	notes: RecipeShoppingNote[];
	choices: RecipeShoppingChoice[];
};

export type RecipeShoppingPlan = {
	// レシピと違う量で入れること・作り置きを使うことの知らせ。
	notices: string[];
	// 入れられない材料があるとき、その知らせ。
	problem: string | null;
	rows: RecipeShoppingPlanRow[];
};

const plain = (text: string | null): RecipeShoppingNote[] =>
	text === null ? [] : [{ text, isShort: false }];

/**
 * レシピの材料を在庫と比べ、買い物メモに入れるものを決める（アプリ用。サーバーで動く）。
 * 決まりは Web の画面（use-recipe-shopping-plan.ts）と同じ関数を使う。
 * 選び方を変えるたびに通信しなくてよいよう、選び方の組み合わせごとの結果を、まとめて返す。
 */
export async function planRecipeShopping({
	recipe,
	wantedYield,
	loadRecipe,
	stockItems,
	dictionaryEntries,
	memoItems,
	usualAmounts,
	standInMode,
}: PlanRecipeShoppingInput): Promise<RecipeShoppingPlan> {
	const ratio =
		recipe.scalable === false
			? 1
			: ratioForYield(recipe.yieldText, wantedYield ?? undefined);
	const dictionary = createIngredientDictionary(dictionaryEntries);
	const flattened = flattenRecipeIngredients(recipe.ingredients);
	const resolved = resolveIngredientLinks(flattened, recipe.linkViews);
	const linked = await loadLinkedShoppingSections(
		resolved,
		loadRecipe,
		collectMadeRecipeStock(stockItems),
		ratio,
	);
	const needs = collectRecipeNeeds(
		resolved,
		linked.sections.flatMap((section) => section.needs),
		ratio,
		dictionary,
	);
	// 選び方の数だけ計画するので、レシピの材料と関係のないメモの項目は、先に除く。
	const relatedMemoItems = memoItems.filter(
		(item) =>
			findInventoryItemByName(needs, item.name, dictionary) !== undefined,
	);
	const itemMemories = Object.fromEntries(
		usualAmounts.map((usual) => [usual.nameKey, usual]),
	);
	const plans = amountModeOptions.flatMap(({ value: amountMode }) =>
		duplicateModeOptions.map(({ value: duplicateMode }) => ({
			amountMode,
			duplicateMode,
			rows: planShoppingFromRecipe({
				needs,
				stockItems,
				memoItems: relatedMemoItems,
				duplicateMode,
				standInMode,
				dictionary,
				amountMode,
				itemMemories,
			}),
		})),
	);
	const [firstPlan] = plans;

	return {
		notices: [
			describeShoppingAmount(recipe.yieldText, ratio),
			...linked.madeUses.map(describeMadeUse),
		].filter((notice) => notice !== null),
		problem: describeLinkedSectionProblems({
			failedNames: linked.failedNames,
			missingNames: [
				...findMissingIngredientLinks(flattened, recipe.linkViews),
				...linked.missingNames,
			],
		}),
		rows: (firstPlan?.rows ?? []).map((row, index) => {
			const { stock, range, merged } = describeRecipeShoppingRow(row);

			return {
				id: row.need.id,
				name: row.need.name,
				amountText: row.need.amountText,
				sectionTitle: row.need.sectionTitle ?? null,
				isOutOfStock: isOutOfStock(row),
				notes: [stock, ...plain(range), ...plain(merged)],
				choices: plans.flatMap(({ amountMode, duplicateMode, rows }) => {
					const chosen = rows[index];

					if (!chosen) {
						return [];
					}

					const { usual, existing } = describeRecipeShoppingRow(chosen);

					return [
						{
							amountMode,
							duplicateMode,
							action: chosen.plan,
							memoItemId: chosen.existing?.id ?? null,
							quantity: chosen.nextQuantity,
							unitLabel: chosen.amount.unitLabel,
							isRecommended: chosen.defaultChecked,
							notes: [...(usual ? [usual] : []), ...plain(existing)],
						},
					];
				}),
			};
		}),
	};
}
