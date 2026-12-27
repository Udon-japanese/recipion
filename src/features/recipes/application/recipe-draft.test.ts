import * as v from "valibot";
import { describe, expect, it } from "vitest";
import {
	setIngredientScaleWeight,
	updateIngredientItem,
} from "../domain/edit-recipe-ingredients";
import { createRecipeEditorDocument } from "../domain/recipe-editor-document";
import { recipeDraftProblems } from "../domain/recipe-editor-messages";
import {
	checkRecipeDraft,
	openRecipeDraft,
	type RecipeDraft,
	readRecipeDraft,
	recipeDraftSchema,
} from "./recipe-draft";
import { checkedRecipeDraftSchema } from "./recipe-response-schema";

function sequentialIds(prefix = "id") {
	let count = 0;

	return () => `${prefix}-${++count}`;
}

const newDraft: RecipeDraft = {
	publicId: "A".repeat(21),
	revision: null,
	name: "鶏の照り焼き",
	yieldText: "2人分",
	sourceUrl: "",
	text: "＜材料＞\n鶏もも肉 1枚\nたれ\n醤油 大さじ2\n\n＜作り方＞\n1. 焼く",
	visibility: "private",
	stocksWhenMade: false,
	scalable: true,
	publicTags: [],
	personalTags: [],
	linkViews: [],
	notice: null,
	carried: "",
};

function createSavedDraft() {
	const createId = sequentialIds();
	const document = createRecipeEditorDocument(
		{
			name: "鶏の照り焼き",
			yieldText: "2人分",
			ingredientText: "鶏もも肉 1枚\n☆たれ\n醤油 大さじ2\nみりん 大さじ1",
			preparationText: "- 筋を切る",
			instructionText: "1. 焼く\n2. [[たれ]]をからめる",
			note: "冷めてもおいしい",
			links: [{ label: "たれ", targetPublicId: "sauce" }],
			publicTags: ["main_dish"],
			personalTags: ["お弁当"],
		},
		createId,
	);
	const chicken = document.ingredients[0];

	if (!chicken) {
		throw new Error("材料が読めていません");
	}

	// Web のプレビューで手直しした材料（文章から読んだ分量と違う）と、増減のしかた。
	const recipe = {
		...document,
		publicId: "B".repeat(21),
		ingredients: setIngredientScaleWeight(
			updateIngredientItem(document.ingredients, chicken.id, {
				name: "鶏もも肉",
				amountText: "大きめ1枚",
			}),
			chicken.id,
			0.5,
		),
		linkViews: [
			{ label: "たれ", target: { publicId: "sauce", name: "万能だれ" } },
		],
	};

	return { recipe, draft: openRecipeDraft(recipe, "r1") };
}

describe("アプリのレシピの下書き", () => {
	it("開いて、そのまま保存すると、中身が変わらない（Web での手直し・増減のしかたも残る）", () => {
		const { recipe, draft } = createSavedDraft();
		const { document: saved } = readRecipeDraft(draft);

		expect(saved.ingredients).toEqual(recipe.ingredients);
		expect(saved.links).toEqual(recipe.links);
		expect(saved.preparations.map(({ text }) => text)).toEqual(["筋を切る"]);
		expect(saved).toMatchObject({
			name: recipe.name,
			note: recipe.note,
			publicTags: recipe.publicTags,
			personalTags: recipe.personalTags,
		});
	});

	it("本文から消したリンクは、保存しない", () => {
		const { draft } = createSavedDraft();
		const { document } = readRecipeDraft({
			...draft,
			text: `${draft.text}\n[[使う]]`,
			linkViews: [
				...draft.linkViews,
				{ label: "使う", target: { publicId: "used", name: "使う" } },
				{ label: "消した", target: { publicId: "removed", name: "消した" } },
			],
		});

		expect(document.links.map(({ label }) => label)).toEqual(["たれ", "使う"]);
	});

	it("プレビューでの手直しは、文章を書き足しても残る", () => {
		const first = checkRecipeDraft(newDraft);
		const [groupId] = first.convertibleGroupIds;
		const chicken = first.recipe.ingredients[0];

		if (!groupId || !chicken) {
			throw new Error("グループと材料が読めていません");
		}

		const converted = checkRecipeDraft(
			{ ...newDraft, carried: first.carried },
			{ nodeId: groupId, weight: null },
		);
		const weighted = checkRecipeDraft(
			{ ...newDraft, carried: converted.carried },
			{ nodeId: chicken.id, weight: 0 },
		);
		const { document: saved } = readRecipeDraft({
			...newDraft,
			text: newDraft.text.replace("大さじ2", "大さじ2\n砂糖 小さじ1"),
			carried: weighted.carried,
		});

		expect(
			saved.ingredients.map((node) => [
				node.name,
				node.type === "ingredient" ? node.scaleWeight : node.type,
			]),
		).toEqual([
			["鶏もも肉", 0],
			["たれ", undefined],
			["醤油", undefined],
			["砂糖", undefined],
		]);
	});

	it.each<[string, Partial<RecipeDraft>, string]>([
		["名前がない", { name: " " }, recipeDraftProblems.nameRequired],
		[
			"引用元が URL ではない",
			{ sourceUrl: "javascript:alert(1)" },
			recipeDraftProblems.invalidSourceUrl,
		],
		[
			"引用元があるのに公開",
			{ sourceUrl: "https://example.com", visibility: "public" },
			"引用元のURLがあるレシピは公開できません",
		],
		["上限を超える", { name: "あ".repeat(101) }, "レシピ名は100文字までです。"],
		[
			"持ち回る状態が壊れている",
			{ carried: "{}" },
			"レシピの入力内容を確認してください",
		],
	])("保存できない理由を返す（%s）", (_label, changes, problem) => {
		expect(() => readRecipeDraft({ ...newDraft, ...changes })).toThrow(problem);
	});

	// アプリ（Kotlin）が読む・送る形の例。変えたら `nr test -u` で書き出し直す。
	it("アプリと共有する例が、今の形と合っている", async () => {
		const { draft } = createSavedDraft();
		const checked = checkRecipeDraft(
			{
				...draft,
				text: `材料は少なめ\n\n${draft.text.replace("＜材料＞", "＜材料（3人分）＞")}`,
			},
			null,
			sequentialIds("new"),
		);

		expect(v.parse(recipeDraftSchema, draft)).toEqual(draft);
		await expect(
			`${JSON.stringify(
				{ draft, checked: v.parse(checkedRecipeDraftSchema, checked) },
				null,
				"\t",
			)}\n`,
		).toMatchFileSnapshot(
			"../../../../shared-data/test-cases/recipe-draft.json",
		);
	});
});
