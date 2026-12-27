import { describeRecipeText } from "../domain/describe-recipe-text";
import type { RecipeLinkView } from "../domain/recipe-links";
import * as styles from "./recipe-view.css";

type RecipeTextProps = {
	text: string;
	linkViews: readonly RecipeLinkView[];
	// リンクを押したとき（リンク先の ID と、押したボタン）。なければ、リンクを押せない文字として表示する。
	onOpenLink?: (publicId: string, trigger: HTMLElement) => void;
};

// 本文を表示する。リンクは、下線つきのボタン（押すと、プレビュー）。
export function RecipeText({ text, linkViews, onOpenLink }: RecipeTextProps) {
	return (
		<>
			{describeRecipeText(text, linkViews).map((part, index) => {
				// 並びは、文章の順のまま。
				const key = `${index}-${part.type}`;

				if (part.type === "link" && onOpenLink) {
					return (
						<button
							key={key}
							type="button"
							className={styles.linkButton}
							aria-haspopup="dialog"
							onClick={(event) =>
								onOpenLink(part.publicId, event.currentTarget)
							}
						>
							{part.text}
						</button>
					);
				}

				return (
					<span
						key={key}
						className={part.type === "missing" ? styles.missingLink : undefined}
					>
						{part.text}
					</span>
				);
			})}
		</>
	);
}
