import { type RecipeLinkView, splitTextByLinks } from "./recipe-links";

export const missingRecipeText = "（見つからないレシピ）";

export type RecipeTextPart =
	| { type: "text"; text: string }
	| { type: "link"; text: string; publicId: string }
	| { type: "missing"; text: string };

// 本文を、表示する文字に分ける。[[ラベル]] は、リンク先の現在の名前にする。
// リンク先を決めていないラベルは、ふつうの文字（括弧なし）。
export function describeRecipeText(
	text: string,
	linkViews: readonly RecipeLinkView[],
): RecipeTextPart[] {
	return splitTextByLinks(text).map((segment) => {
		if (segment.type === "text") {
			return segment;
		}

		const view = linkViews.find(({ label }) => label === segment.label);

		if (!view) {
			return { type: "text", text: segment.label };
		}

		return view.target
			? { type: "link", text: view.target.name, publicId: view.target.publicId }
			: { type: "missing", text: missingRecipeText };
	});
}
