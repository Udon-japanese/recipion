import { foldText } from "#/text/fold-text";
import type { ParsedRecipeIngredientNode } from "./parse-recipe-ingredients";

export type RecipeEditorSuggestion = {
	type: "group" | "ingredient";
	label: string;
};

export function getRecipeEditorSuggestions(
	nodes: readonly ParsedRecipeIngredientNode[],
	query = "",
): RecipeEditorSuggestion[] {
	const suggestions: RecipeEditorSuggestion[] = [];
	const registeredLabels = new Set<string>();

	function addSuggestion(suggestion: RecipeEditorSuggestion) {
		const normalizedLabel = foldText(suggestion.label);

		if (registeredLabels.has(normalizedLabel)) {
			return;
		}

		registeredLabels.add(normalizedLabel);
		suggestions.push(suggestion);
	}

	for (const node of nodes) {
		if (node.type === "group") {
			addSuggestion({
				type: "group",
				label: node.name,
			});

			for (const child of node.children) {
				addSuggestion({
					type: "ingredient",
					label: child.name,
				});
			}

			continue;
		}

		addSuggestion({
			type: "ingredient",
			label: node.name,
		});
	}

	const normalizedQuery = foldText(query);

	if (normalizedQuery.length === 0) {
		return suggestions;
	}

	return suggestions.filter((suggestion) =>
		foldText(suggestion.label).includes(normalizedQuery),
	);
}
