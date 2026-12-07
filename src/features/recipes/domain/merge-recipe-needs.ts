import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import {
	type IngredientDictionary,
	toCanonicalIngredientName,
} from "#/features/ingredients/domain/ingredient-dictionary";
import { normalizeIngredientName } from "#/features/ingredients/domain/normalize-ingredient-name";
import {
	formatAmounts,
	formatQuantity,
} from "#/features/quantity/domain/format-quantity";
import {
	type RecipeShoppingNeed,
	withRangeUpperBound,
} from "./plan-shopping-from-recipe";
import { scaleRecipeNeed } from "./scale-recipe-need";

// 同じ単位の仲間（重さ・体積）にそろえるための係数。大さじ1＝15ml、小さじ1＝5ml、カップ1＝200ml。
const massUnitGrams: Record<string, number> = { g: 1, kg: 1000 };
const volumeUnitMilliliters: Record<string, number> = {
	ml: 1,
	cc: 1,
	l: 1000,
	大さじ: 15,
	小さじ: 5,
	カップ: 200,
};

type Dimension = "mass" | "volume" | `unit:${string}`;

function dimensionOf(need: RecipeShoppingNeed): Dimension {
	const unit = need.unitLabel?.toLocaleLowerCase("ja-JP") ?? "";

	if (unit in massUnitGrams) {
		return "mass";
	}

	if (unit in volumeUnitMilliliters) {
		return "volume";
	}

	return `unit:${unit}`;
}

function round(value: number): number {
	return Number(value.toFixed(6));
}

// まとめる鍵：見出し＋同じ食材（辞書の代表の名前 → カタログの食材 → 正規化した名前）。
function groupKey(
	need: RecipeShoppingNeed,
	dictionary: IngredientDictionary | undefined,
): string {
	const name = toCanonicalIngredientName(need.name, dictionary);
	const catalogId = findIngredientCatalogEntry(name)?.id;

	return `${need.sectionTitle ?? ""}|${catalogId ?? normalizeIngredientName(name)}`;
}

// 同じ仲間の、数量のある行を、1つにまとめる。同じ単位ならその単位で、違う単位（大さじと小さじなど）なら g / ml で表す。
function sumLines(lines: readonly RecipeShoppingNeed[]): {
	quantity: number;
	unitLabel: string | null;
} {
	const [first] = lines;

	if (!first) {
		return { quantity: 0, unitLabel: null };
	}

	const dimension = dimensionOf(first);
	const isSameLabel = lines.every((line) => line.unitLabel === first.unitLabel);

	if (dimension === "mass") {
		const grams = lines.reduce(
			(sum, line) =>
				sum +
				(line.quantity ?? 0) *
					(massUnitGrams[line.unitLabel?.toLocaleLowerCase("ja-JP") ?? ""] ??
						1),
			0,
		);

		return isSameLabel && first.unitLabel === "kg"
			? { quantity: round(grams / 1000), unitLabel: "kg" }
			: { quantity: round(grams), unitLabel: "g" };
	}

	if (dimension === "volume") {
		if (isSameLabel) {
			return {
				quantity: round(
					lines.reduce((sum, line) => sum + (line.quantity ?? 0), 0),
				),
				unitLabel: first.unitLabel,
			};
		}

		const milliliters = lines.reduce(
			(sum, line) =>
				sum +
				(line.quantity ?? 0) *
					(volumeUnitMilliliters[
						line.unitLabel?.toLocaleLowerCase("ja-JP") ?? ""
					] ?? 1),
			0,
		);

		return { quantity: round(milliliters), unitLabel: "ml" };
	}

	return {
		quantity: round(lines.reduce((sum, line) => sum + (line.quantity ?? 0), 0)),
		unitLabel: first.unitLabel,
	};
}

// 計量の単位は、数量の前に置く（「大さじ1と1/2」）。それ以外は、あとに置く（「200g」「2個」）。
const leadingUnits = new Set(["大さじ", "小さじ", "カップ"]);

// 分量の数と単位を並べる（1,000g 以上は kg、1,000ml・1,000cc 以上は L。範囲は、両端がそろうときだけ）。
function describeAmounts(
	quantities: readonly number[],
	unitLabel: string | null,
	separator: string,
): string {
	const display = formatAmounts(
		quantities,
		unitLabel,
		(quantity) =>
			formatQuantity(quantity, {
				grouping: false,
				allowFractions: unitLabel === null || !(unitLabel in massUnitGrams),
			}).replace(" ", "と"),
		{ grouping: false },
	);
	const text = display.texts.join(separator);

	return display.unitLabel !== null && leadingUnits.has(display.unitLabel)
		? `${display.unitLabel}${text}`
		: `${text}${display.unitLabel ?? ""}`;
}

export function describeAmount(
	quantity: number,
	unitLabel: string | null,
): string {
	return describeAmounts([quantity], unitLabel, "");
}

// 範囲の分量の表記（「120~140g」「大さじ2~3」「1~1.5kg」）。
export function describeAmountRange(
	range: { min: number; max: number },
	unitLabel: string | null,
): string {
	return describeAmounts([range.min, range.max], unitLabel, "~");
}

/**
 * 同じ食材の行（別名を含む。同じまとまり＝リンク先のレシピごと、の中だけ）を、1行にまとめる。
 * - 数量を同じ単位に換算できる行は、合算する（大さじ2＋大さじ1＝大さじ3。大さじ1＋小さじ1＝20ml）。
 * - 「少し」「適量」など数量のない行は、まとめた行の補足にする（数量のある行がなければ、数量のない1行にする）。
 * - 換算できない行（「1本」と「大さじ2」など）は、まとめず、別の行のままにする。
 * - 他のレシピへのリンクの行は、そのまま。
 * まとめた行は、`mergedAmountTexts` に元の分量の原文を残す（内訳の表示用）。
 */
export function mergeRecipeNeeds(
	needs: readonly RecipeShoppingNeed[],
	dictionary?: IngredientDictionary,
): RecipeShoppingNeed[] {
	const groups = new Map<string, RecipeShoppingNeed[]>();
	const order: (string | RecipeShoppingNeed)[] = [];

	for (const need of needs) {
		if (need.linkedRecipe) {
			order.push(need);
			continue;
		}

		const key = groupKey(need, dictionary);
		const group = groups.get(key);

		if (group) {
			group.push(need);
		} else {
			groups.set(key, [need]);
			order.push(key);
		}
	}

	return order.flatMap((entry): RecipeShoppingNeed[] => {
		if (typeof entry !== "string") {
			return [entry];
		}

		const lines = groups.get(entry) ?? [];

		if (lines.length === 1) {
			return lines;
		}

		const quantified = lines.filter((line) => line.quantity !== null);
		const unquantified = lines.filter((line) => line.quantity === null);
		const unquantifiedTexts = unquantified.map(
			(line) => line.amountText ?? "量の指定なし",
		);

		// 数量のある行を、換算できる仲間ごとに分ける（出てきた順）。
		const buckets = new Map<Dimension, RecipeShoppingNeed[]>();

		for (const line of quantified) {
			const dimension = dimensionOf(line);

			buckets.set(dimension, [...(buckets.get(dimension) ?? []), line]);
		}

		if (buckets.size === 0) {
			const [first] = lines;

			return first
				? [
						{
							...first,
							amountText: unquantifiedTexts[0] ?? first.amountText,
							mergedAmountTexts: unquantifiedTexts,
						},
					]
				: [];
		}

		return [...buckets.values()].map((bucketLines, index) => {
			const [first] = bucketLines;
			const { quantity, unitLabel } = sumLines(bucketLines);
			const supplements = index === 0 ? unquantifiedTexts : [];
			const base = describeAmount(quantity, unitLabel);

			// まとめた行は、範囲ではない（上限を足した数量になる）。言い換えも、まとめた数量には合わないので外す。
			const {
				range: _range,
				alternate: _alternate,
				...rest
			} = first as RecipeShoppingNeed;

			return {
				...rest,
				quantity,
				unitLabel,
				amountText:
					supplements.length > 0
						? `${base}（＋${supplements.join("、")}）`
						: base,
				mergedAmountTexts: [
					...bucketLines.map((line) => line.amountText ?? ""),
					...supplements,
				].filter((text) => text !== ""),
			};
		});
	});
}

/**
 * 在庫と比べる材料の一覧にする（買い物メモへ入れるときと、在庫で作れるかの判定で共通）。
 * - このレシピの材料（リンクの行を除く）に、割合を掛ける。リンク先の材料（linkedNeeds）は、割合を掛けてあるもの。
 * - 範囲の分量（60~70g）は、上限で比べる。同じ食材の行は、1行にまとめる。
 */
export function collectRecipeNeeds(
	resolvedNeeds: readonly RecipeShoppingNeed[],
	linkedNeeds: readonly RecipeShoppingNeed[],
	ratio: number,
	dictionary?: IngredientDictionary,
): RecipeShoppingNeed[] {
	return mergeRecipeNeeds(
		[
			...resolvedNeeds
				.filter((need) => !need.linkedRecipe)
				.map((need) => scaleRecipeNeed(need, ratio)),
			...linkedNeeds,
		].map(withRangeUpperBound),
		dictionary,
	);
}
