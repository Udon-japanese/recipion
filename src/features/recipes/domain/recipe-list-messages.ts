// 自分のレシピの一覧の文（{query} は、使うときに差し込む）。アプリにも渡す。
export const recipeListMessages = {
	noQueryMatch: "「{query}」に合うレシピは見つかりませんでした。",
	noConditionMatch: "選んだ条件に合うレシピは見つかりませんでした。",
	noMakeable: "在庫で作れるレシピは見つかりませんでした。",
	noTagMatch: "選んだタグに合うレシピは見つかりませんでした。",
	noPublicRecipe: "まだ、ほかの人が公開したレシピはありません。",
	// みんなのレシピの、材料のちょい見せ（{names} は先頭の材料名、{count} は残りの数）。
	moreIngredients: "{names} ほか{count}品",
	makeableFilter: "在庫で作れる",
	comparing: "在庫と比べています...",
	compareFailed:
		"在庫と比べられませんでした。時間をおいて、もう一度お試しください。",
};
