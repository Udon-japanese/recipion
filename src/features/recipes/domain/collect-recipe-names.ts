import type { RecipeEditorIngredientNode } from "./recipe-editor-document";
import { stripLinkBrackets } from "./recipe-links";
import { normalizeGroupName } from "./reconcile-recipe-ingredients";

// 作り方・下準備で補完する、材料とグループの名前。
export function collectRecipeNames(
	nodes: readonly RecipeEditorIngredientNode[],
): string[] {
	return nodes.flatMap((node) =>
		node.type === "group"
			? [normalizeGroupName(node.name), ...collectRecipeNames(node.children)]
			: [stripLinkBrackets(node.name)],
	);
}
