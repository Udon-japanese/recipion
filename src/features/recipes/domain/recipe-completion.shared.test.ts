import { describe, expect, it } from "vitest";
import shared from "../../../../shared-data/test-cases/recipe-completion.json";
import { collectRecipeNames } from "./collect-recipe-names";
import {
	applyRecipeTextCompletion,
	getRecipeTextCompletion,
} from "./get-recipe-text-completions";
import { emptyIngredientSyncState } from "./reconcile-recipe-ingredients";
import { reconcileFromText } from "./sync-recipe-text";

const { targets, links, users, recipes, names, cases } = shared;

// 「|」は、カーソルの位置。applied は、先頭の候補を入れたあと。
describe("レシピの本文の補完（アプリと共通のデータ）", () => {
	it.each(cases)("$title", (testCase) => {
		const caret = testCase.text.indexOf("|");
		const text = testCase.text.replace("|", "");
		const completion = getRecipeTextCompletion(
			text,
			caret,
			testCase.names ?? [],
			{ targets, links, others: { users, recipes } },
			{ includeExact: testCase.isComposing ?? false },
		);
		const applied =
			completion && applyRecipeTextCompletion(text, completion, 0);

		expect({
			labels: completion?.items.map((item) => item.label) ?? [],
			applied:
				applied &&
				`${applied.text.slice(0, applied.caret)}|${applied.text.slice(applied.caret)}`,
			link: completion?.items[0]?.link ?? null,
		}).toEqual(testCase.expected);
	});

	it("材料の文章から、作り方で補完する名前を集める", () => {
		expect(
			collectRecipeNames(
				reconcileFromText(emptyIngredientSyncState, names.text).nodes,
			),
		).toEqual(names.expected);
	});
});
