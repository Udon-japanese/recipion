import * as v from "valibot";
import { describe, expect, it } from "vitest";
import listCases from "../../../../shared-data/test-cases/recipe-list.json";
import textCases from "../../../../shared-data/test-cases/recipe-text.json";
import viewExample from "../../../../shared-data/test-cases/recipe-view.json";
import { recipeShoppingLimits } from "../application/plan-recipe-shopping";
import { viewableRecipeSchema } from "../application/recipe-response-schema";
import { cookMessages } from "./describe-recipe-consumption";
import {
	amountModeOptions,
	duplicateModeOptions,
} from "./describe-recipe-shopping-row";
import { describeRecipeText, missingRecipeText } from "./describe-recipe-text";
import {
	collectOwnRecipeTags,
	filterOwnRecipes,
	parseOwnRecipeTagFilters,
} from "./filter-own-recipes";
import { formatRecipeTemplateText } from "./format-recipe-editor-text";
import { recipeCompletionRules } from "./get-recipe-text-completions";
import { newRecipeYieldTexts } from "./household-size";
import { linkedRecipeRules } from "./link-ingredient-needs";
import { leadingUnits } from "./merge-recipe-needs";
import { groupEndPattern } from "./parse-recipe-ingredients";
import {
	maxSearchQueryLength,
	maxSearchTermLength,
	maxSearchTerms,
} from "./public-recipe-search";
import { recipeEditorMessages } from "./recipe-editor-messages";
import { recipeLinkRules } from "./recipe-links";
import { recipeListMessages } from "./recipe-list-messages";
import { recipeOwnerMessages } from "./recipe-owner-messages";
import {
	conflictChoiceOptions,
	parentMergeMessages,
} from "./recipe-parent-messages";
import { recipeSnapshotSectionLabels } from "./recipe-snapshot";
import {
	isPublicRecipeTag,
	personalTagMessages,
	publicRecipeTagCategories,
	recipeTagLimits,
} from "./recipe-tags";
import { buildRecipeTips, formatRecipeTips } from "./recipe-tips";
import { recipeVisibilityLabels } from "./recipe-visibility-label";
import { recipeYieldRules } from "./recipe-yield";
import { scaledAmountUnits } from "./scale-amount";
import { scaleWeightOptions } from "./scale-weight";
import { recipeHeadingRules } from "./split-recipe-sections";
import {
	recipeUnlockMessages,
	unlistedShareRules,
} from "./unlisted-share-link";

// 正規表現は、元の文字列と、大文字小文字を区別しないかを書き出す。
function toShared(_key: string, value: unknown) {
	return value instanceof RegExp
		? { source: value.source, ignoreCase: value.ignoreCase }
		: value;
}

// アプリ（Kotlin）が読むデータ。正本は TS。変えたら `nr test -u` で書き出し直す。
describe("アプリと共有するレシピのデータ", () => {
	it("書き出したタグ・公開範囲・検索とリンクの決まりが、今の TS と合っている", async () => {
		await expect(
			`${JSON.stringify(
				{
					publicTagCategories: publicRecipeTagCategories.map(
						({ label, tags }) => ({
							label,
							tags: tags.map(([id, tagLabel]) => ({ id, label: tagLabel })),
						}),
					),
					maxSearchTags: recipeTagLimits.maxSearchTags,
					visibilityLabels: recipeVisibilityLabels,
					search: {
						maxQueryLength: maxSearchQueryLength,
						maxTerms: maxSearchTerms,
						maxTermLength: maxSearchTermLength,
					},
					link: {
						labelMaxLength: recipeLinkRules.labelMaxLength,
						pattern: recipeLinkRules.pattern,
						missingText: missingRecipeText,
					},
					linkedRecipe: linkedRecipeRules,
					shopping: {
						limits: recipeShoppingLimits,
						amountModes: amountModeOptions,
						duplicateModes: duplicateModeOptions,
					},
					cookMessages,
					unlistedShare: unlistedShareRules,
					unlockMessages: recipeUnlockMessages,
					ownerMessages: recipeOwnerMessages,
					editor: {
						templateText: formatRecipeTemplateText(),
						newYieldTexts: newRecipeYieldTexts,
						tagLimits: {
							maxPublicTags: recipeTagLimits.maxPublicTags,
							maxPersonalTags: recipeTagLimits.maxPersonalTags,
							personalTagMaxLength: recipeTagLimits.personalTagMaxLength,
						},
						personalTagMessages,
						messages: recipeEditorMessages,
						tips: formatRecipeTips(
							buildRecipeTips({ canLinkOwn: true, canLinkOthers: true }),
						),
					},
					completion: {
						...recipeCompletionRules,
						groupEnd: groupEndPattern,
						heading: recipeHeadingRules,
					},
					parentMerge: {
						choices: conflictChoiceOptions,
						messages: parentMergeMessages,
					},
					listMessages: recipeListMessages,
					snapshotSectionLabels: recipeSnapshotSectionLabels,
					yield: recipeYieldRules,
					scaleWeights: scaleWeightOptions,
					scaledAmountUnits,
					leadingUnits,
				},
				toShared,
				"\t",
			)}\n`,
		).toMatchFileSnapshot("../../../../shared-data/generated/recipe.json");
	});
});

describe("自分のレシピの絞り込み（アプリと共通のデータ）", () => {
	const recipes = listCases.recipes.map((recipe) => ({
		...recipe,
		publicTags: recipe.publicTags.filter(isPublicRecipeTag),
	}));

	it.each(listCases.filters)("$title", ({ query, tags, expected }) => {
		const filters = parseOwnRecipeTagFilters(
			tags.map(({ kind, tag }) => ({
				kind: kind === "public" ? "public" : "personal",
				tag,
			})),
		);

		expect(
			filterOwnRecipes(recipes, query, filters).map(({ name }) => name),
		).toEqual(expected);
	});

	it("使っているタグは、公開用は語の一覧の順、個人用は多い順で、重複なし", () => {
		expect(collectOwnRecipeTags(recipes)).toEqual(listCases.usedTags);
	});
});

describe("本文のリンク（アプリと共通のデータ）", () => {
	it.each(textCases.cases)("$text", ({ text, parts }) => {
		expect(describeRecipeText(text, textCases.linkViews)).toEqual(parts);
	});
});

describe("レシピの応答の例（アプリと共通のデータ）", () => {
	it("契約の形に合っている", () => {
		expect(v.safeParse(viewableRecipeSchema, viewExample).issues).toBe(
			undefined,
		);
	});
});
