// もとのレシピの変更を、アプリで取り込む。比べるのと、選んだ結果の組み立ては、サーバーで行う（Web は、同じ計算をブラウザで行う）。
import * as v from "valibot";
import { UserFacingError } from "#/errors/user-facing-error";
import { sha256Hex } from "#/features/moderation/domain/content-hash";
import { withExpectedUserId } from "#/integrations/better-auth/expected-user";
import {
	applyMergedSnapshot,
	countConflicts,
	mergeRecipeSnapshots,
	resolveSectionText,
	type SectionMerge,
} from "../domain/merge-recipe-snapshot";
import {
	describeParentMergeLead,
	parentMergedNotice,
} from "../domain/recipe-parent-messages";
import {
	createRecipeSnapshot,
	type RecipeSnapshot,
	recipeSnapshotSectionLabels,
} from "../domain/recipe-snapshot";
import { openRecipeDraft, type RecipeDraft } from "./recipe-draft";
import type { RecipeDetail } from "./recipe-repository";

const lines = v.array(v.string());

export const parentChangesSchema = v.object({
	lead: v.string(),
	// 比べた内容の印。取り込む・取り込まないときに、同じ内容のままかを確かめる。
	compared: v.string(),
	sections: v.array(
		v.object({
			label: v.string(),
			blocks: v.array(
				v.variant("kind", [
					v.object({
						kind: v.literal("ok"),
						source: v.picklist(["base", "parent", "mine"]),
						lines,
					}),
					v.object({ kind: v.literal("conflict"), parent: lines, mine: lines }),
				]),
			),
		}),
	),
});

export type ParentChanges = v.InferOutput<typeof parentChangesSchema>;

const comparedInput = {
	publicId: v.pipe(v.string(), v.minLength(1), v.maxLength(100)),
	compared: v.pipe(v.string(), v.maxLength(100)),
};

export const dismissComparedChangesInputSchema =
	withExpectedUserId(comparedInput);

export const applyParentChangesInputSchema = withExpectedUserId({
	...comparedInput,
	// 部分ごとの、ぶつかりの順の選び方。
	choices: v.pipe(
		v.array(
			v.pipe(v.array(v.picklist(["parent", "mine", "both"])), v.maxLength(500)),
		),
		v.maxLength(10),
	),
});

type MergeSource = {
	parentName: string;
	parentAuthorName: string | null;
	base: RecipeSnapshot;
	current: RecipeSnapshot;
};

// もとのレシピか、このレシピが変わると、別の印になる。
export function createComparedMark(
	source: MergeSource,
	recipe: RecipeDetail,
): Promise<string> {
	return sha256Hex(
		JSON.stringify([source.base, source.current, createRecipeSnapshot(recipe)]),
	);
}

function mergeSections(
	source: MergeSource,
	recipe: RecipeDetail,
): SectionMerge[] {
	return mergeRecipeSnapshots({
		base: source.base,
		parent: source.current,
		mine: createRecipeSnapshot(recipe),
	});
}

export async function describeParentChanges(
	source: MergeSource,
	recipe: RecipeDetail,
): Promise<ParentChanges> {
	const merges = mergeSections(source, recipe);

	return {
		lead: describeParentMergeLead(
			{ name: source.parentName, authorName: source.parentAuthorName },
			countConflicts(merges),
		),
		compared: await createComparedMark(source, recipe),
		sections: merges.map(({ section, blocks }) => ({
			label: recipeSnapshotSectionLabels[section],
			blocks,
		})),
	};
}

// 取り込んだ結果の下書き（本人が、エディタで確かめて保存する）。
export function applyParentChanges(
	source: MergeSource,
	own: { recipe: RecipeDetail; revision: string },
	choices: v.InferOutput<typeof applyParentChangesInputSchema>["choices"],
): RecipeDraft {
	const merged = createRecipeSnapshot(own.recipe);

	mergeSections(source, own.recipe).forEach(({ section, blocks }, index) => {
		const text = resolveSectionText(blocks, choices[index] ?? []);

		if (text === null) {
			throw new UserFacingError("どちらにするかを、すべて選んでください", {
				code: "INVALID_INPUT",
			});
		}

		merged[section] = text;
	});

	return openRecipeDraft(
		{ ...own.recipe, ...applyMergedSnapshot(own.recipe, merged) },
		own.revision,
		{
			notice: parentMergedNotice,
			parent: { parentPublicId: null, parentSnapshot: source.current },
		},
	);
}
