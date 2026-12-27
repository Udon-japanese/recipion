// エディタの文章と、材料（手直しを含む）をそろえる。Web のエディタと、アプリの下書き（recipe-draft.ts）で使う。
import {
	formatRecipeEditorText,
	formatRecipeTemplateText,
} from "./format-recipe-editor-text";
import { parseRecipeIngredients } from "./parse-recipe-ingredients";
import type { RecipeEditorDocument } from "./recipe-editor-document";
import {
	createIngredientSyncState,
	emptyIngredientSyncState,
	type IngredientSyncState,
	reconcileRecipeIngredients,
} from "./reconcile-recipe-ingredients";
import { splitRecipeSections } from "./split-recipe-sections";

export function reconcileFromText(
	sync: IngredientSyncState,
	text: string,
	createId?: () => string,
): IngredientSyncState {
	const ingredientText = splitRecipeSections(text).ingredientText;
	// 材料と決めた行は、本文にまだ残っているものだけ覚える（行を書き換えたら、推定に戻る）。
	const presentLines = new Set(
		ingredientText.split(/\r?\n/u).map((line) => line.trim()),
	);
	const plainLines = sync.plainLines.filter((line) => presentLines.has(line));

	return reconcileRecipeIngredients(
		{ ...sync, plainLines },
		parseRecipeIngredients(ingredientText, { plainLines }),
		createId,
	);
}

// エディタを開いたときの、文章と材料。document がなければ、新規登録（見出しの雛形）。
export function openRecipeText(document: RecipeEditorDocument | undefined): {
	text: string;
	sync: IngredientSyncState;
} {
	const text = document
		? formatRecipeEditorText(document)
		: formatRecipeTemplateText();
	const sync = document
		? createIngredientSyncState(document.ingredients)
		: emptyIngredientSyncState;

	return { text, sync: reconcileFromText(sync, text) };
}
