import {
	formatAmountForUnit,
	formatStockAmount,
	formatStockAmountWithUnit,
} from "#/features/quantity/domain/format-quantity";
import type { MadeRecipeUse } from "./made-recipe-stock";
import { describeAmount } from "./merge-recipe-needs";
import type {
	DuplicateMode,
	RecipeShoppingRow,
	ShoppingAmountMode,
} from "./plan-shopping-from-recipe";

// 「買い物メモに入れる」の画面の文。Web の画面と、アプリへの API の応答で使う。

export const duplicateModeOptions: readonly {
	value: DuplicateMode;
	label: string;
}[] = [
	{ value: "max", label: "多い方に合わせる" },
	{ value: "sum", label: "合算する" },
	{ value: "skip", label: "追加しない" },
];

export const amountModeOptions: readonly {
	value: ShoppingAmountMode;
	label: string;
}[] = [
	{ value: "usual", label: "いつもの量（前に入れた・買った量）" },
	{ value: "recipe", label: "レシピの量" },
];

// 在庫のできあがり（作り置き）を使うときの知らせ。
export function describeMadeUse(use: MadeRecipeUse): string {
	return `在庫の${use.name}を${formatStockAmount(use.quantity, "count")}回分、使います。その分の材料は、入れません。`;
}

// 在庫がない（登録がないか、0）か。
export function isOutOfStock(row: RecipeShoppingRow): boolean {
	return (
		row.stock.kind === "judged" &&
		row.stock.judgment.status === "short" &&
		!row.stock.judgment.hasStock
	);
}

export type RecipeShoppingNote = { text: string; isShort: boolean };

function describeMemoAmount(amount: RecipeShoppingRow["amount"]): string {
	return formatAmountForUnit(amount.quantity, amount.unitLabel);
}

function describeStock(row: RecipeShoppingRow): RecipeShoppingNote {
	const base = describeStockBase(row);

	// 使うかを本人が選ぶ代わりの食材（設定・形の決まった冷凍）は、足りているとは判定せず、在庫の量とともに知らせる。
	// 量を満たすものだけが入っている（足りないものは、知らせない）。
	const standIns =
		row.stock.kind === "judged" ? row.stock.askStandIns : undefined;

	if (!standIns || standIns.length === 0) {
		return base;
	}

	const names = standIns
		.map((standIn) =>
			standIn.isPresenceOnly
				? standIn.name
				: `${standIn.name} ${formatStockAmountWithUnit(standIn.quantity, standIn.stockUnitCode, standIn.stockUnitLabel)}`,
		)
		.join("、");

	return {
		...base,
		text: `${base.text}（${names}の在庫で足ります。使うなら、外してください）`,
	};
}

function describeStockBase(row: RecipeShoppingRow): RecipeShoppingNote {
	if (row.stock.kind === "unknown") {
		return { text: "在庫の情報なし", isShort: true };
	}

	if (row.stock.kind === "unmanaged") {
		return { text: "管理しない材料", isShort: false };
	}

	const { judgment } = row.stock;

	if (row.stock.standInName) {
		return {
			text: `${row.stock.standInName}の在庫で足りています`,
			isShort: false,
		};
	}

	if (judgment.status === "enough") {
		return {
			text:
				judgment.basis === "presence" ? "足りている（在庫あり）" : "足りている",
			isShort: false,
		};
	}

	if (judgment.shortage !== null) {
		return {
			text: `あと ${formatAmountForUnit(judgment.shortage, row.recipeAmount.unitLabel)}`,
			isShort: true,
		};
	}

	return {
		text: judgment.isRegistered ? "在庫が0" : "在庫なし",
		isShort: true,
	};
}

function describeExisting(row: RecipeShoppingRow): string | null {
	if (!row.existing) {
		return null;
	}

	const current = formatAmountForUnit(
		row.existing.quantity,
		row.existing.unitLabel,
	);

	if (row.plan === "update") {
		return `メモに「${row.existing.name} ${current}」あり → ${formatAmountForUnit(row.nextQuantity, row.existing.unitLabel)}に更新`;
	}

	const label = `メモに「${row.existing.name} ${current}」あり`;

	// 変更しない理由を示す（チェックできない理由が、分かるように）。
	switch (row.keepReason) {
		case "already-enough":
			return `${label}（メモの数量で足りているため、変更なし）`;
		case "skip-mode":
			return `${label}（「追加しない」の設定のため、そのまま）`;
		case "incomparable-unit":
			return `${label}（単位が違うため、そのまま）`;
		default:
			return label;
	}
}

function describeUsualAmount(
	row: RecipeShoppingRow,
): RecipeShoppingNote | null {
	if (!row.isUsualAmount) {
		return null;
	}

	const usual = `いつもの量：${describeMemoAmount(row.amount)}`;

	if (row.usualShortfall === null) {
		return { text: usual, isShort: false };
	}

	// 細かい端数は、小数第1位に切り上げて見せる（0.181818個 → 0.2個）。
	const shortfall = formatAmountForUnit(
		Math.ceil(row.usualShortfall * 10 - 1e-9) / 10,
		row.recipeAmount.unitLabel,
	);

	return { text: `${usual}では、あと ${shortfall}足りません`, isShort: true };
}

export type RecipeShoppingRowNotes = {
	stock: RecipeShoppingNote;
	usual: RecipeShoppingNote | null;
	range: string | null;
	merged: string | null;
	existing: string | null;
};

// 材料の行に添える文（在庫・いつもの量・範囲の分量・まとめた行・メモにあるもの）。
export function describeRecipeShoppingRow(
	row: RecipeShoppingRow,
): RecipeShoppingRowNotes {
	const { range, unitLabel, mergedAmountTexts = [] } = row.need;

	return {
		stock: describeStock(row),
		usual: describeUsualAmount(row),
		range: range
			? `多い方の${describeAmount(range.max, unitLabel)}で比べています`
			: null,
		merged:
			mergedAmountTexts.length > 1
				? `${mergedAmountTexts.length}行をまとめています（${mergedAmountTexts.join(" ＋ ")}）`
				: null,
		existing: describeExisting(row),
	};
}
