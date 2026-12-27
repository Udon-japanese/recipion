import type { RecipeShoppingNeed } from "./plan-shopping-from-recipe";
import { type RecipeLinkView, splitTextByLinks } from "./recipe-links";
import { normalizeYieldUnit, parseRecipeYield } from "./recipe-yield";
import { weightedRatio } from "./scale-weight";

// 材料の名前の [[ラベル]] を、買い物メモの材料に直す。
// - 名前が [[ラベル]] だけで、リンク先が見つかる：他のレシピで作るもの（linkedRecipe）。そのレシピの材料を、展開して使う。
// - 名前が [[ラベル]] だけで、リンク先が見つからない（削除された・見られない）：買い物の候補にしない。
// - リンク先を決めていない [[ラベル]]、文章の途中にある [[ラベル]]：ふつうの材料として、ラベル（またはリンク先の名前）を名前にする（括弧は除く）。
export function resolveIngredientLinks(
	needs: readonly RecipeShoppingNeed[],
	linkViews: readonly RecipeLinkView[],
): RecipeShoppingNeed[] {
	return needs.flatMap((need) => {
		const segments = splitTextByLinks(need.name);

		if (!segments.some((segment) => segment.type === "link")) {
			return [need];
		}

		const [only] = segments;

		if (segments.length === 1 && only.type === "link") {
			const view = linkViews.find(
				(candidate) => candidate.label === only.label,
			);

			if (view && !view.target) {
				return [];
			}

			if (view?.target) {
				return [
					{
						...need,
						name: view.target.name,
						linkedRecipe: view.target,
					},
				];
			}
		}

		const name = segments
			.map((segment) =>
				segment.type === "text"
					? segment.text
					: (linkViews.find((view) => view.label === segment.label)?.target
							?.name ?? segment.label),
			)
			.join("")
			.replace(/\s+/gu, " ")
			.trim();

		return [name === "" ? need : { ...need, name }];
	});
}

// 数を、そのまま「何回分」と読む単位。
const batchUnits = ["量", "倍"];

// アプリ（Kotlin）と共有する決まり（shared-data/generated/recipe.json に書き出す）。
export const linkedRecipeRules = {
	batchUnits,
	// 1度に取るリンク先の数の上限（画面と、API の入力）。
	maxTargets: 30,
	// 材料の下に、この段まで最初から開く（その先は、押して開く）。
	initiallyOpenDepth: 2,
};

// リンク先のレシピの、何回分を使うか（割合）。
// - 単位のない分数、「量」「倍」：その数（半分＝0.5、2倍＝2）
// - リンク先のできあがりと同じ単位（「人分」「個」など。最後の「分」は比べない）：数÷リンク先のできあがりの数
// - 数量がない、ほかの単位（g など。リンク先のできあがりの量が分からない）、リンク先が増減できない：1回分
function linkedRecipeRatio(
	need: Pick<RecipeShoppingNeed, "quantity" | "unitLabel">,
	targetYieldText: string,
): number {
	const { quantity, unitLabel } = need;

	if (quantity === null || !Number.isFinite(quantity) || quantity <= 0) {
		return 1;
	}

	if (unitLabel === null || batchUnits.includes(unitLabel)) {
		return quantity;
	}

	const targetYield = parseRecipeYield(targetYieldText);

	if (
		targetYield &&
		normalizeYieldUnit(unitLabel) === normalizeYieldUnit(targetYield.suffix)
	) {
		return quantity / targetYield.quantity;
	}

	return 1;
}

type LinkedNeed = Pick<
	RecipeShoppingNeed,
	"quantity" | "unitLabel" | "scaleWeight"
>;

type LinkedTarget = { yieldText: string; scalable?: boolean };

// リンク先のレシピを、何回分作るか。このレシピの割合（量を変えたとき）× リンクの行の割合。
// - リンクの行の増減のしかた（やや控えめなど）は、このレシピの割合に掛ける。
// - リンク先が「この分量で作る」（scalable が false）なら、いつも1回分。
export function linkedRecipeBatchRatio(
	need: LinkedNeed,
	target: LinkedTarget,
	parentRatio: number,
): number {
	return target.scalable === false
		? 1
		: wantedBatchRatio(need, target, parentRatio);
}

// 1回分でない量が要るのに、リンク先が「この分量で作る」ため、1回分のままにしているか。
export function isFixedLinkedBatch(
	need: LinkedNeed,
	target: LinkedTarget,
	parentRatio: number,
): boolean {
	return (
		target.scalable === false &&
		wantedBatchRatio(need, target, parentRatio) !== 1
	);
}

function wantedBatchRatio(
	need: LinkedNeed,
	target: LinkedTarget,
	parentRatio: number,
): number {
	return (
		weightedRatio(parentRatio, need.scaleWeight) *
		linkedRecipeRatio(need, target.yieldText)
	);
}

// 名前が [[ラベル]] だけの材料のうち、リンク先が見つからない（削除された・見られない）もののラベル。
// resolveIngredientLinks は、これらを買い物の候補から外す。外したことを、画面で知らせるために使う。
export function findMissingIngredientLinks(
	needs: readonly Pick<RecipeShoppingNeed, "name">[],
	linkViews: readonly RecipeLinkView[],
): string[] {
	return needs.flatMap((need) => {
		const segments = splitTextByLinks(need.name);
		const [only] = segments;

		if (segments.length !== 1 || only.type !== "link") {
			return [];
		}

		const view = linkViews.find((candidate) => candidate.label === only.label);

		return view && !view.target ? [only.label] : [];
	});
}
