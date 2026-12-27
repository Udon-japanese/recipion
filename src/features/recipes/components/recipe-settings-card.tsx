import { Link } from "@tanstack/react-router";
import { useId, useState } from "react";
import { Button } from "#/components/button/button";
import { Card } from "#/components/card/card";
import { Checkbox } from "#/components/checkbox/checkbox";
import { SelectBox } from "#/components/field/field";
import { Note } from "#/components/note/note";
import { recipeEditorMessages } from "../domain/recipe-editor-messages";
import type { RecipeVisibility } from "../domain/recipe-link-permission";
import {
	type PublicRecipeTag,
	publicRecipeTagLabel,
} from "../domain/recipe-tags";
import { recipeVisibilityLabels } from "../domain/recipe-visibility-label";
import * as styles from "./recipe-settings-card.css";
import { RecipeTagDialog } from "./recipe-tag-dialog";

type RecipeSettingsCardProps = {
	visibility: RecipeVisibility;
	onVisibilityChange: (value: RecipeVisibility) => void;
	// 引用元のURLが入っているか（入っているレシピは、公開できない）。
	hasSourceUrl: boolean;
	stocksWhenMade: boolean;
	onStocksWhenMadeChange: (value: boolean) => void;
	// 量を変えられるか（チェックの「この分量で作る」は、その反対）。
	scalable: boolean;
	onScalableChange: (value: boolean) => void;
	publicTags: readonly PublicRecipeTag[];
	onPublicTagsChange: (tags: PublicRecipeTag[]) => void;
	personalTags: readonly string[];
	onPersonalTagsChange: (tags: string[]) => void;
	personalTagSuggestions?: readonly string[];
};

const visibilityOrder: readonly RecipeVisibility[] = [
	"private",
	"unlisted",
	"public",
];

function isRecipeVisibility(value: string): value is RecipeVisibility {
	return visibilityOrder.some((visibility) => visibility === value);
}

// 付けたタグの一覧の文（なければ「なし」）。
function describeTags(
	publicTags: readonly PublicRecipeTag[],
	personalTags: readonly string[],
): string {
	const labels = [...publicTags.map(publicRecipeTagLabel), ...personalTags];

	return labels.length === 0 ? "なし" : labels.join("・");
}

// レシピの設定（公開範囲・作り置き・この分量で作る・タグ）。設定が増えても、行が1つずつ増えるだけにする。
// 公開を選んだら、注意書きを出す（保存するときの確認でも、もう一度出す。recipe-editor.tsx）。
export function RecipeSettingsCard({
	visibility,
	onVisibilityChange,
	hasSourceUrl,
	stocksWhenMade,
	onStocksWhenMadeChange,
	scalable,
	onScalableChange,
	publicTags,
	onPublicTagsChange,
	personalTags,
	onPersonalTagsChange,
	personalTagSuggestions,
}: RecipeSettingsCardProps) {
	const [isTagSheetOpen, setIsTagSheetOpen] = useState(false);
	const tagsId = useId();
	const headingId = useId();
	const visibilityId = useId();
	const stocksId = useId();
	const fixedId = useId();

	return (
		<section className={styles.container} aria-labelledby={headingId}>
			<h2 className={styles.heading} id={headingId}>
				設定
			</h2>
			<Card>
				<ul className={styles.list}>
					<li className={styles.row}>
						<div className={styles.text}>
							<label className={styles.label} htmlFor={visibilityId}>
								公開範囲
							</label>
							<span className={styles.hint}>
								{recipeEditorMessages.visibilityHints[visibility]}
							</span>
						</div>
						<div className={styles.select}>
							<SelectBox
								id={visibilityId}
								value={visibility}
								onChange={(event) => {
									if (isRecipeVisibility(event.target.value)) {
										onVisibilityChange(event.target.value);
									}
								}}
							>
								{visibilityOrder.map((option) => (
									<option
										key={option}
										value={option}
										disabled={hasSourceUrl && option !== "private"}
									>
										{recipeVisibilityLabels[option]}
									</option>
								))}
							</SelectBox>
						</div>
					</li>
					<li className={styles.row}>
						<div className={styles.text}>
							<label className={styles.label} htmlFor={stocksId} aria-hidden>
								{recipeEditorMessages.stocksWhenMade.label}
							</label>
							<span className={styles.hint}>
								{recipeEditorMessages.stocksWhenMade.hint}
							</span>
						</div>
						<Checkbox
							id={stocksId}
							label={recipeEditorMessages.stocksWhenMade.label}
							checked={stocksWhenMade}
							onChange={(event) => onStocksWhenMadeChange(event.target.checked)}
						/>
					</li>
					<li className={styles.row}>
						<div className={styles.text}>
							<label className={styles.label} htmlFor={fixedId} aria-hidden>
								{recipeEditorMessages.fixedAmount.label}
							</label>
							<span className={styles.hint}>
								{recipeEditorMessages.fixedAmount.hint}
							</span>
						</div>
						<Checkbox
							id={fixedId}
							label={recipeEditorMessages.fixedAmount.label}
							checked={!scalable}
							onChange={(event) => onScalableChange(!event.target.checked)}
						/>
					</li>
					<li className={styles.row}>
						<div className={styles.text}>
							<span className={styles.label} id={tagsId}>
								タグ
							</span>
							<span className={styles.hint}>
								{describeTags(publicTags, personalTags)}
							</span>
						</div>
						<Button
							variant="secondary"
							size="sm"
							aria-describedby={tagsId}
							onClick={() => setIsTagSheetOpen(true)}
						>
							選ぶ
						</Button>
					</li>
				</ul>
			</Card>
			<RecipeTagDialog
				open={isTagSheetOpen}
				onOpenChange={setIsTagSheetOpen}
				publicTags={publicTags}
				onPublicTagsChange={onPublicTagsChange}
				personalTags={personalTags}
				onPersonalTagsChange={onPersonalTagsChange}
				personalTagSuggestions={personalTagSuggestions}
			/>

			{hasSourceUrl ? (
				<Note tone="warn">
					{recipeEditorMessages.sourceUrlBlocksPublishing}
				</Note>
			) : null}
			{visibility === "unlisted" ? (
				<p className={styles.note}>{recipeEditorMessages.unlistedHint}</p>
			) : null}
			{visibility !== "private" ? (
				<Note tone="info">
					{recipeEditorMessages.publishNotes.ownWords}
					{recipeEditorMessages.publishNotes.profile}（
					<Link to="/profile" target="_blank" rel="noreferrer">
						プロフィール
					</Link>
					で変えられます）。{recipeEditorMessages.publishNotes.moderation}（
					<Link to="/terms" target="_blank" rel="noreferrer">
						利用規約
					</Link>
					）。
				</Note>
			) : null}
		</section>
	);
}
