import {
	findMissingIngredientLinks,
	linkedRecipeBatchRatio,
	resolveIngredientLinks,
} from "../domain/link-ingredient-needs";
import type { MadeRecipeUse } from "../domain/made-recipe-stock";
import {
	flattenRecipeIngredients,
	type RecipeShoppingNeed,
} from "../domain/plan-shopping-from-recipe";
import { scaleRecipeNeed } from "../domain/scale-recipe-need";
import type { RecipeIngredientSource } from "./recipe-repository";

export type LinkedShoppingSection = {
	publicId: string;
	// 例：「和風ドレッシングの材料」
	title: string;
	needs: RecipeShoppingNeed[];
};

export type LinkedShoppingSections = {
	sections: LinkedShoppingSection[];
	// 在庫のできあがり（作り置き）から使う分。この分の材料は、sections に含めない。
	madeUses: MadeRecipeUse[];
	// 読み込めなかった（通信の失敗など）、リンク先のレシピの名前。
	failedNames: string[];
	// 見つからなかった（削除された・見られなくなった）、リンク先のレシピの名前。
	missingNames: string[];
};

// リンク先の材料が入っていないことの知らせ（なければ null）。黙って材料を落とさない。
export function describeLinkedSectionProblems(
	result: Pick<LinkedShoppingSections, "failedNames" | "missingNames">,
): string | null {
	const messages = [
		result.failedNames.length > 0
			? `${result.failedNames.join("、")}の材料を読み込めませんでした`
			: null,
		result.missingNames.length > 0
			? `${[...new Set(result.missingNames)].join("、")}は見つからないため、材料に入れていません`
			: null,
	].filter((message) => message !== null);

	return messages.length > 0 ? `${messages.join("。")}。` : null;
}

function round(value: number): number {
	return Number(value.toFixed(6));
}

// リンクをたどる深さの上限（リンクが輪になっていても、止まるように、たどっている途中のレシピは展開しない）。
const maxDepth = 3;

/**
 * 材料が、他のレシピへのリンクのとき、そのレシピの材料を取ってきて、まとまり（リンク先の名前ごと）にする。
 * - リンク先の中にあるリンクも、たどる。リンク先が見つからないレシピは、含めない（名前を返し、画面で知らせる）。
 * - リンクの行の分量は、リンク先の何回分を使うかの割合（半分・2倍・2人分など）。材料の分量に掛ける。入れ子のときは掛け合わせる。
 * - 同じレシピに複数のリンクがあるときは、割合を足して、1つのまとまりにする。
 * - 在庫に、リンク先のできあがり（作り置き。madeStock：元のレシピの publicId → 回分）があれば、その分を先に使い、
 *   材料の展開は、足りない分だけにする（全部まかなえるなら、そのレシピの材料は含めない）。
 */
export async function loadLinkedShoppingSections(
	needs: readonly RecipeShoppingNeed[],
	loadRecipe: (publicId: string) => Promise<RecipeIngredientSource | null>,
	madeStock: ReadonlyMap<string, number> = new Map(),
	// 元のレシピの人数を変えたときの割合（リンク先にも掛ける）。needs は、割合を掛ける前のもの。
	ratio = 1,
): Promise<LinkedShoppingSections> {
	const remainingMade = new Map(madeStock);
	const madeUses = new Map<string, MadeRecipeUse>();
	const failedNames: string[] = [];
	const missingNames: string[] = [];
	const failedPublicIds = new Set<string>();
	// 出てきた順。割合は、リンクをたどった道すじごとの割合の合計。
	const entries = new Map<
		string,
		{
			recipe: RecipeIngredientSource;
			resolved: RecipeShoppingNeed[];
			ratio: number;
		}
	>();

	async function expand(
		linkedNeeds: readonly RecipeShoppingNeed[],
		depth: number,
		scale: number,
		path: ReadonlySet<string>,
	) {
		for (const need of linkedNeeds) {
			const target = need.linkedRecipe;

			if (
				!target ||
				path.has(target.publicId) ||
				failedPublicIds.has(target.publicId) ||
				depth > maxDepth
			) {
				continue;
			}

			let entry = entries.get(target.publicId);

			if (!entry) {
				let recipe: RecipeIngredientSource | null;

				try {
					recipe = await loadRecipe(target.publicId);
				} catch {
					failedNames.push(target.name);
					failedPublicIds.add(target.publicId);
					continue;
				}

				if (!recipe) {
					missingNames.push(target.name);
					failedPublicIds.add(target.publicId);
					continue;
				}

				const flattened = flattenRecipeIngredients(recipe.ingredients);

				// リンク先の中の、見つからないリンク（材料に入らない）も、知らせる。
				missingNames.push(
					...findMissingIngredientLinks(flattened, recipe.linkViews).filter(
						(name) => !missingNames.includes(name),
					),
				);
				entry = {
					recipe,
					resolved: resolveIngredientLinks(flattened, recipe.linkViews),
					ratio: 0,
				};
				entries.set(target.publicId, entry);
			}

			const wanted = linkedRecipeBatchRatio(need, entry.recipe, scale);

			// 在庫のできあがりを先に使い、足りない分だけ、材料を展開する。
			const available = remainingMade.get(target.publicId) ?? 0;
			const used = round(Math.min(available, wanted));

			if (used > 0) {
				remainingMade.set(target.publicId, round(available - used));
				madeUses.set(target.publicId, {
					publicId: target.publicId,
					name: entry.recipe.name,
					quantity: round(
						(madeUses.get(target.publicId)?.quantity ?? 0) + used,
					),
				});
			}

			const ratio = round(wanted - used);

			if (ratio <= 0) {
				continue;
			}

			entry.ratio += ratio;

			await expand(
				entry.resolved.filter((item) => item.linkedRecipe),
				depth + 1,
				ratio,
				new Set([...path, target.publicId]),
			);
		}
	}

	await expand(
		needs.filter((need) => need.linkedRecipe),
		1,
		ratio,
		new Set(),
	);

	// 全部を在庫のできあがりでまかなったレシピは、材料を含めない。
	const sections = [...entries]
		.filter(([, { ratio }]) => ratio > 0)
		.map(([publicId, { recipe, resolved, ratio }]) => ({
			publicId,
			title: `${recipe.name}の材料`,
			needs: resolved
				.filter((item) => !item.linkedRecipe)
				.map((item) => ({
					...scaleRecipeNeed(item, ratio),
					id: `${publicId}/${item.id}`,
					sectionTitle: `${recipe.name}の材料`,
				})),
		}));

	return {
		sections,
		madeUses: [...madeUses.values()],
		failedNames,
		missingNames,
	};
}
