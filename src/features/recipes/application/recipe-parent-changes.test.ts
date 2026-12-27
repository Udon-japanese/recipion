import * as v from "valibot";
import { describe, expect, it } from "vitest";
import { createRecipeEditorDocument } from "../domain/recipe-editor-document";
import { createRecipeSnapshot } from "../domain/recipe-snapshot";
import { checkRecipeDraft, readRecipeDraft } from "./recipe-draft";
import {
	applyParentChanges,
	createComparedMark,
	describeParentChanges,
	parentChangesSchema,
} from "./recipe-parent-changes";

function createRecipe(ingredientText: string, note: string) {
	return {
		...createRecipeEditorDocument({
			name: "カレー",
			yieldText: "2人分",
			ingredientText,
			instructionText: "1. 煮る",
			note,
		}),
		publicId: "child",
		linkViews: [],
	};
}

const base = createRecipe("玉ねぎ 1個\n水 400ml\nにんじん 1本", "");
const parent = createRecipe("玉ねぎ 2個\n水 400ml\nにんじん 2本", "");
const child = createRecipe("玉ねぎ 3個\n水 400ml\nにんじん 1本", "辛め");
const source = {
	parentName: "基本のカレー",
	parentAuthorName: "花子",
	base: createRecipeSnapshot(base),
	current: createRecipeSnapshot(parent),
};

describe("もとのレシピの変更を、アプリで取り込む", () => {
	// アプリ（Kotlin）が読む形の例。変えたら `nr test -u` で書き出し直す。
	it("変わった部分と、選ぶところを返す", async () => {
		const changes = await describeParentChanges(source, child);

		expect(changes.lead).toContain("花子さんの『基本のカレー』");
		expect(changes.lead).toContain("1か所");
		await expect(
			`${JSON.stringify(v.parse(parentChangesSchema, changes), null, "\t")}\n`,
		).toMatchFileSnapshot(
			"../../../../shared-data/test-cases/recipe-parent-changes.json",
		);
	});

	it.each([
		{ choice: "parent", onion: ["玉ねぎ 2個"] },
		{ choice: "mine", onion: ["玉ねぎ 3個"] },
		{ choice: "both", onion: ["玉ねぎ 3個", "玉ねぎ 2個"] },
	] as const)("選んだとおりの下書きになる（$choice）", ({ choice, onion }) => {
		const draft = applyParentChanges(
			source,
			{ recipe: child, revision: "r1" },
			[[choice]],
		);
		// 保存前の確認を通しても、取り込んだもとのレシピの中身は残る。
		const { document, parent: carried } = readRecipeDraft({
			...draft,
			carried: checkRecipeDraft(draft).carried,
		});

		expect(createRecipeSnapshot(document)).toMatchObject({
			ingredients: [...onion, "水 400ml", "にんじん 2本"].join("\n"),
			note: "辛め",
		});
		expect(draft.revision).toBe("r1");
		expect(carried.parentSnapshot).toEqual(source.current);
	});

	it("選んでいないところがあれば、断る", () => {
		expect(() =>
			applyParentChanges(source, { recipe: child, revision: "r1" }, []),
		).toThrow("すべて選んで");
	});

	it("比べた印は、もとのレシピか自分のレシピが変わると、変わる", async () => {
		const marks = await Promise.all([
			createComparedMark(source, child),
			createComparedMark({ ...source, current: source.base }, child),
			createComparedMark(source, base),
		]);

		expect(new Set(marks).size).toBe(3);
		expect(await createComparedMark(source, child)).toBe(marks[0]);
	});
});
