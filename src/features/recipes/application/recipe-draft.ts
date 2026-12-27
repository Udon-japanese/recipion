// アプリのレシピの下書き。文章の解析と、手直しとの突き合わせを、サーバーで行う（Web は、同じ計算をブラウザで行う）。
import * as v from "valibot";
import { UserFacingError } from "#/errors/user-facing-error";
import { withExpectedUserId } from "#/integrations/better-auth/expected-user";
import {
	hasEmptyIngredientGroup,
	setIngredientScaleWeight,
} from "../domain/edit-recipe-ingredients";
import {
	createRecipeEditorDocument,
	type RecipeEditorDocument,
} from "../domain/recipe-editor-document";
import { recipeDraftProblems } from "../domain/recipe-editor-messages";
import { extractLinkLabels, maxLinksPerRecipe } from "../domain/recipe-links";
import {
	type RecipeSnapshot,
	recipeSnapshotSchema,
} from "../domain/recipe-snapshot";
import {
	emptyIngredientSyncState,
	findGroupsConvertibleToIngredient,
	type IngredientSyncState,
	markGroupAsIngredient,
} from "../domain/reconcile-recipe-ingredients";
import { splitRecipeSections } from "../domain/split-recipe-sections";
import { openRecipeText, reconcileFromText } from "../domain/sync-recipe-text";
import {
	INVALID_RECIPE_DOCUMENT_MESSAGE,
	recipeEditorDocumentSchema,
	validateRecipeEditorDocument,
} from "../domain/validate-recipe-editor-document";
import type { RecipeDetail } from "./recipe-repository";

const { ingredients, cover, visibility, publicTags } =
	recipeEditorDocumentSchema.entries;

const text = (maxLength: number) => v.pipe(v.string(), v.maxLength(maxLength));
const lines = v.array(v.string());

export const recipeDraftSchema = v.object({
	// 新規登録では、アプリが先に決める（送り直しても、同じレシピになる）。
	publicId: v.pipe(v.string(), v.regex(/^[A-Za-z0-9_-]{21,40}$/u)),
	// 編集を開いたときの版。新規登録は null。
	revision: v.nullable(text(40)),
	// 上限を超えたときの具体的な文は、findRecipeLimitViolation。ここは構造の安全弁。
	name: text(1000),
	yieldText: text(1000),
	sourceUrl: text(3000),
	text: text(40_000),
	visibility,
	stocksWhenMade: v.boolean(),
	scalable: v.boolean(),
	publicTags,
	personalTags: v.pipe(v.array(text(1000)), v.maxLength(50)),
	// 本文の [[ラベル]] が指すレシピ。target がないのは、リンク先が消えたもの。
	linkViews: v.pipe(
		v.array(
			v.object({
				label: text(1000),
				target: v.nullable(v.object({ publicId: text(100), name: text(1000) })),
			}),
		),
		v.maxLength(maxLinksPerRecipe * 2),
	),
	// 画面の上に出す知らせ（もとにしたレシピ・取り込んだ変更）。
	notice: v.nullable(text(1000)),
	// アプリが中身を見ずに、そのまま返すもの（carriedSchema の JSON。新規登録の初めは空）。
	carried: text(300_000),
});

export type RecipeDraft = v.InferOutput<typeof recipeDraftSchema>;

const carriedSchema = v.object({
	nodes: ingredients,
	sources: v.array(v.tuple([v.string(), v.string()])),
	edited: lines,
	dismissed: lines,
	plainLines: lines,
	scaleWeights: v.array(v.tuple([v.string(), v.number()])),
	cover,
	parentPublicId: v.nullable(text(100)),
	parentSnapshot: v.nullable(recipeSnapshotSchema),
});

// もとにしたレシピとのつながり。
export type DraftParent = {
	// 「このレシピをもとに作る」の、もとのレシピ。
	parentPublicId: string | null;
	// 変更を取り込んだときの、もとのレシピの中身。
	parentSnapshot: RecipeSnapshot | null;
};

const noParent: DraftParent = { parentPublicId: null, parentSnapshot: null };

type Carried = {
	sync: IngredientSyncState;
	cover: RecipeEditorDocument["cover"];
	parent: DraftParent;
};

function writeCarried({ sync, cover, parent }: Carried): string {
	return JSON.stringify({
		nodes: sync.nodes,
		sources: [...sync.sources],
		edited: [...sync.edited],
		dismissed: sync.dismissed,
		plainLines: sync.plainLines,
		scaleWeights: [...(sync.scaleWeights ?? [])],
		cover,
		...parent,
	});
}

function readCarried(json: string): Carried {
	if (json === "") {
		return { sync: emptyIngredientSyncState, cover: null, parent: noParent };
	}

	const result = v.safeParse(
		v.pipe(v.string(), v.parseJson(), carriedSchema),
		json,
	);

	if (!result.success) {
		throw new UserFacingError(INVALID_RECIPE_DOCUMENT_MESSAGE, {
			code: "INVALID_INPUT",
		});
	}

	const {
		cover,
		sources,
		edited,
		scaleWeights,
		parentPublicId,
		parentSnapshot,
		...rest
	} = result.output;

	return {
		cover,
		parent: { parentPublicId, parentSnapshot },
		sync: {
			...rest,
			sources: new Map(sources),
			edited: new Set(edited),
			scaleWeights: new Map(scaleWeights),
		},
	};
}

// 保存済みのレシピを、アプリのエディタで開く。revision が null なら、recipe の中身で、新しいレシピを作る。
export function openRecipeDraft(
	recipe: RecipeDetail,
	revision: string | null,
	{
		notice = null,
		parent = noParent,
	}: { notice?: string | null; parent?: DraftParent } = {},
): RecipeDraft {
	const { text, sync } = openRecipeText(recipe);

	return {
		publicId: recipe.publicId,
		revision,
		name: recipe.name,
		yieldText: recipe.yieldText,
		sourceUrl: recipe.sourceUrl ?? "",
		text,
		visibility: recipe.visibility ?? "private",
		stocksWhenMade: recipe.stocksWhenMade ?? false,
		scalable: recipe.scalable ?? true,
		publicTags: recipe.publicTags ?? [],
		personalTags: recipe.personalTags ?? [],
		linkViews: recipe.linkViews,
		notice,
		carried: writeCarried({ sync, cover: recipe.cover ?? null, parent }),
	};
}

type CreateId = () => string;

function toDocument(
	draft: RecipeDraft,
	{ sync, cover }: Pick<Carried, "sync" | "cover">,
	createId?: CreateId,
): RecipeEditorDocument {
	const sections = splitRecipeSections(draft.text);
	const usedLabels = new Set(extractLinkLabels([draft.text]));

	return {
		...createRecipeEditorDocument(
			{
				name: draft.name,
				yieldText: draft.yieldText,
				preparationText: sections.preparationText,
				instructionText: sections.instructionText,
				note: sections.note,
				sourceUrl: draft.sourceUrl,
				visibility: draft.visibility,
				stocksWhenMade: draft.stocksWhenMade,
				scalable: draft.scalable,
				cover,
				publicTags: draft.publicTags,
				personalTags: draft.personalTags,
				// 本文から消したリンクは、保存しない。
				links: draft.linkViews.flatMap(({ label, target }) =>
					target && usedLabels.has(label)
						? [{ label, targetPublicId: target.publicId }]
						: [],
				),
			},
			createId,
		),
		ingredients: sync.nodes,
	};
}

// 保存できない理由（なければ null）。
function findProblem(document: RecipeEditorDocument): string | null {
	if (document.name === "") {
		return recipeDraftProblems.nameRequired;
	}

	if (hasEmptyIngredientGroup(document.ingredients)) {
		return recipeDraftProblems.emptyGroup;
	}

	if (!v.is(recipeEditorDocumentSchema.entries.sourceUrl, document.sourceUrl)) {
		return recipeDraftProblems.invalidSourceUrl;
	}

	try {
		validateRecipeEditorDocument(document);

		return null;
	} catch (error) {
		if (error instanceof UserFacingError) {
			return error.message;
		}

		throw error;
	}
}

// 保存前の確認での手直し。名前や分量は、文章を書き換えて直す。
// weight があれば、その材料の増減のしかたを変える。なければ、グループと推定された行を、材料として読む。
const draftEditSchema = v.object({
	nodeId: text(100),
	weight: v.nullable(v.number()),
});

export const checkRecipeDraftInputSchema = withExpectedUserId({
	draft: recipeDraftSchema,
	edit: v.nullable(draftEditSchema),
});

export const saveRecipeDraftInputSchema = withExpectedUserId({
	draft: recipeDraftSchema,
	// ほかの画面で保存されていても、上書きする（本人が選んだとき）。
	overwrite: v.boolean(),
});

function applyEdit(
	sync: IngredientSyncState,
	{ nodeId, weight }: v.InferOutput<typeof draftEditSchema>,
	text: string,
	createId?: CreateId,
): IngredientSyncState {
	return weight === null
		? reconcileFromText(markGroupAsIngredient(sync, nodeId), text, createId)
		: {
				...sync,
				nodes: setIngredientScaleWeight(sync.nodes, nodeId, weight),
			};
}

// 保存前の確認に出すもの。
export function checkRecipeDraft(
	draft: RecipeDraft,
	edit: v.InferOutput<typeof draftEditSchema> | null = null,
	createId?: CreateId,
) {
	const { sync: previous, cover, parent } = readCarried(draft.carried);
	const reconciled = reconcileFromText(previous, draft.text, createId);
	const sync = edit
		? applyEdit(reconciled, edit, draft.text, createId)
		: reconciled;
	const document = toDocument(draft, { sync, cover }, createId);
	const sections = splitRecipeSections(draft.text);

	return {
		carried: writeCarried({ sync, cover, parent }),
		recipe: {
			...document,
			publicId: draft.publicId,
			linkViews: draft.linkViews,
		},
		// 「材料にする」ができるグループの ID。
		convertibleGroupIds: [...findGroupsConvertibleToIngredient(sync)],
		// 種類を決められず、保存されない文章。
		unclassifiedBlocks: sections.unclassifiedBlocks,
		// 見出しの「材料（4人分）」から読んだ、できあがりの量。
		headingYieldText: sections.yieldText,
		problem: findProblem(document),
	};
}

// 保存する内容。保存できなければ、理由を投げる。
export function readRecipeDraft(draft: RecipeDraft): {
	document: RecipeEditorDocument;
	parent: DraftParent;
} {
	const { sync, cover, parent } = readCarried(draft.carried);
	const document = toDocument(draft, {
		sync: reconcileFromText(sync, draft.text),
		cover,
	});
	const problem = findProblem(document);

	if (problem !== null) {
		throw new UserFacingError(problem, { code: "INVALID_INPUT" });
	}

	return { document, parent };
}
