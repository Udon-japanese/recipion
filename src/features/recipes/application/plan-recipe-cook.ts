import {
	createIngredientDictionary,
	type IngredientDictionary,
	type IngredientDictionaryEntry,
} from "#/features/ingredients/domain/ingredient-dictionary";
import type { InventoryListItem } from "#/features/inventory/application/inventory-query-repository";
import type { InventoryUnitCode } from "#/features/inventory/domain/inventory-unit";
import type { LotRounding } from "#/features/inventory/domain/lot-unit-decrease";
import {
	describeAlternative,
	describeChoice,
	describeDeducted,
	skippedLabels,
} from "../domain/describe-recipe-consumption";
import type { StandInMode } from "../domain/find-stand-ins";
import {
	findMissingIngredientLinks,
	resolveIngredientLinks,
} from "../domain/link-ingredient-needs";
import {
	collectMadeRecipeStock,
	planMadeRecipeConsumption,
} from "../domain/made-recipe-stock";
import { collectRecipeNeeds } from "../domain/merge-recipe-needs";
import {
	chooseAlternative,
	planRecipeConsumption,
	type RecipeConsumptionRow,
	type RecipeConsumptionStockItem,
} from "../domain/plan-recipe-consumption";
import { flattenRecipeIngredients } from "../domain/plan-shopping-from-recipe";
import type { RecipeEditorIngredientNode } from "../domain/recipe-editor-document";
import type { RecipeLinkView } from "../domain/recipe-links";
import { ratioForYield, scaleRecipeYieldText } from "../domain/recipe-yield";
import { summarizeConsumptionRows } from "../domain/summarize-consumption-rows";
import {
	describeLinkedSectionProblems,
	loadLinkedShoppingSections,
} from "./load-linked-shopping-sections";
import type { RecipeIngredientSource } from "./recipe-repository";

type LoadRecipe = (publicId: string) => Promise<RecipeIngredientSource | null>;

const loadNothing: LoadRecipe = async () => null;

/**
 * 「つくった！」で、在庫から何をどれだけ引くかを決める（引くのは、呼んだ側）。
 * 在庫のできあがり（作り置き）を先に引く。その分の材料は、引かない。
 */
export async function planRecipeCook({
	ingredients,
	linkViews,
	loadRecipe = loadNothing,
	stockItems,
	usesMadeStock,
	ratio,
	dictionary,
	standInMode,
	lotRounding,
}: {
	ingredients: readonly RecipeEditorIngredientNode[];
	linkViews: readonly RecipeLinkView[];
	loadRecipe?: LoadRecipe;
	stockItems: readonly RecipeConsumptionStockItem[];
	// リンク先のレシピは、在庫のできあがりがあれば、それから使うか。
	usesMadeStock: boolean;
	ratio: number;
	dictionary?: IngredientDictionary;
	standInMode?: StandInMode;
	lotRounding?: LotRounding;
}): Promise<{ rows: RecipeConsumptionRow[]; linkProblem: string | null }> {
	const flattened = flattenRecipeIngredients(ingredients);
	const resolved = resolveIngredientLinks(flattened, linkViews);
	const linked = await loadLinkedShoppingSections(
		resolved,
		loadRecipe,
		usesMadeStock ? collectMadeRecipeStock(stockItems) : new Map(),
		ratio,
	);
	const needs = collectRecipeNeeds(
		resolved,
		linked.sections.flatMap((section) => section.needs),
		ratio,
		dictionary,
	);

	return {
		rows: [
			...planMadeRecipeConsumption(linked.madeUses, stockItems),
			...planRecipeConsumption(
				needs,
				stockItems,
				standInMode,
				dictionary,
				lotRounding,
			),
		],
		linkProblem: describeLinkedSectionProblems({
			failedNames: linked.failedNames,
			missingNames: [
				...findMissingIngredientLinks(flattened, linkViews),
				...linked.missingNames,
			],
		}),
	};
}

// 1つの食材から引く分。
export type RecipeCookDeduction = {
	inventoryItemId: string;
	stockUnitCode: InventoryUnitCode;
	stockUnitLabel: string;
	// 引く量（在庫の単位）。
	quantity: number;
	amountText: string;
	note: string | null;
};

export type RecipeCookRow = {
	id: string;
	name: string;
	deduction: RecipeCookDeduction;
};

// 本人が選ぶまで引かない材料。
export type RecipeCookChoice = {
	id: string;
	name: string;
	text: string;
	options: { label: string; deduction: RecipeCookDeduction }[];
};

export type RecipeCookPlan = {
	// 引けない材料があるとき、その知らせ。
	problem: string | null;
	// つくった記録に残す量。
	yieldText: string;
	// できあがりを在庫に入れるときの、回分。
	batches: number;
	rows: RecipeCookRow[];
	choices: RecipeCookChoice[];
	// 引かない材料（理由ごと）。
	skipped: { label: string; names: string[] }[];
	// 引く先の、引く前の在庫（量を直すときの、換算と上限に使う）。
	stockItems: InventoryListItem[];
};

function toDeduction(row: RecipeConsumptionRow): RecipeCookDeduction[] {
	const { amount, note } = describeDeducted(row);

	return row.target && row.deduct !== null && row.deduct > 0
		? [
				{
					inventoryItemId: row.target.inventoryItemId,
					stockUnitCode: row.target.stockUnitCode,
					stockUnitLabel: row.target.stockUnitLabel,
					quantity: row.deduct,
					amountText: amount,
					note,
				},
			]
		: [];
}

// アプリに渡す計画。文も Web と同じものを付ける。
export async function planRecipeCookForClient({
	recipe,
	wantedYield,
	loadRecipe,
	stockItems,
	dictionaryEntries,
	usesMadeStock,
}: {
	recipe: RecipeIngredientSource;
	// 見ているできあがりの数（null は、レシピの量）。
	wantedYield: number | null;
	loadRecipe: LoadRecipe;
	stockItems: readonly InventoryListItem[];
	dictionaryEntries: readonly IngredientDictionaryEntry[];
	usesMadeStock: boolean;
}): Promise<RecipeCookPlan> {
	const ratio =
		recipe.scalable === false
			? 1
			: ratioForYield(recipe.yieldText, wantedYield ?? undefined);
	const { rows, linkProblem } = await planRecipeCook({
		ingredients: recipe.ingredients,
		linkViews: recipe.linkViews,
		loadRecipe,
		stockItems,
		usesMadeStock,
		ratio,
		dictionary: createIngredientDictionary(dictionaryEntries),
	});
	const summary = summarizeConsumptionRows(rows, new Set());
	const cookRows = summary.deducted.flatMap((row) =>
		toDeduction(row).map((deduction) => ({
			id: row.need.id,
			name: row.need.name,
			deduction,
		})),
	);
	const choices = summary.hasAlternatives.map((row) => ({
		id: row.need.id,
		name: row.need.name,
		text: describeChoice(row),
		options: row.alternatives.flatMap((alternative) =>
			toDeduction(chooseAlternative(row, alternative)).map((deduction) => ({
				label: describeAlternative(alternative),
				deduction,
			})),
		),
	}));
	const targetIds = new Set(
		[
			...cookRows.map((row) => row.deduction),
			...choices.flatMap((choice) =>
				choice.options.map((option) => option.deduction),
			),
		].map((deduction) => deduction.inventoryItemId),
	);

	return {
		problem: linkProblem,
		yieldText: scaleRecipeYieldText(recipe.yieldText, ratio),
		batches: ratio,
		rows: cookRows,
		choices,
		skipped: summary.skipped.map(({ reason, names }) => ({
			label: skippedLabels[reason],
			names,
		})),
		stockItems: stockItems.filter((item) =>
			targetIds.has(item.inventoryItemId),
		),
	};
}
