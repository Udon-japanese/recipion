import { describePurchaseUnit } from "#/features/inventory/domain/inventory-lot";
import {
	formatStockAmount,
	formatStockAmountWithUnit,
} from "#/features/quantity/domain/format-quantity";
import { madeRecipeNeedIdPrefix } from "./made-recipe-stock";
import type {
	RecipeConsumptionAlternative,
	RecipeConsumptionRow,
} from "./plan-recipe-consumption";
import type { SkippedReason } from "./summarize-consumption-rows";

// 「つくった！」の結果の文。Web の画面と、アプリへの API の応答で使う。

// 引いた量を直す・元に戻すときの文（{…} は、使うときに差し込む）。アプリにも渡す。
export const cookMessages = {
	invalidQuantity:
		"量を確かめてください（例：2、0.5、1/2）。使わなかったときは「使わなかった」を押してください",
	notConvertible:
		"{unit}から{stockUnit}に直せませんでした。{stockUnit}で打ってください",
	overStock: "在庫は{amount}までです",
	corrected: "{amount}から直しました",
	unreturnedProduction:
		"{name}は、すでに使っていたため、{batches}回分は、在庫から減らせませんでした。",
};

export const skippedLabels: Record<SkippedReason, string> = {
	"no-stock": "在庫にないため、引いていません",
	unmeasurable:
		"量が決まっていない（または換算できない）ため、減らしていません",
	"presence-only": "「ある」で管理しているため、減らしていません",
	unmanaged: "管理しない材料のため、減らしていません",
};

// ロットの換算で量った内訳（例：1個＝110gを2個（切り上げ））。換算を使っていなければ null。
function describeLotPortions(row: RecipeConsumptionRow): string | null {
	const portions = row.lotPortions ?? [];

	if (portions.length === 0) {
		return null;
	}

	const unit = row.target?.stockUnitLabel ?? "";
	const code = row.target?.stockUnitCode ?? "count";

	return portions
		.map(
			(portion) =>
				`${describePurchaseUnit(portion.purchaseUnit)}を${formatStockAmountWithUnit(portion.quantity, code, unit)}${portion.isRoundedUp ? "（切り上げ）" : ""}`,
		)
		.join("、");
}

// 引いた行を、材料（左）と数量（右）、補足（あれば）に分ける。
export function describeDeducted(row: RecipeConsumptionRow): {
	amount: string;
	note: string | null;
} {
	const unit = row.target?.stockUnitLabel ?? "";
	const code = row.target?.stockUnitCode ?? "count";

	if (row.need.id.startsWith(madeRecipeNeedIdPrefix)) {
		return {
			amount: `${formatStockAmount(row.deduct ?? 0, "count")}${unit}`,
			note: "在庫のできあがりから（材料は引いていません）",
		};
	}

	const amount = formatStockAmountWithUnit(row.deduct ?? 0, code, unit);
	const lotNote = describeLotPortions(row);

	if (row.status === "partial") {
		return {
			amount,
			note: [
				`在庫が足りず、ある分だけ（必要な量は${formatStockAmountWithUnit(row.required ?? 0, code, unit)}）`,
				lotNote,
			]
				.filter((note) => note !== null)
				.join("。"),
		};
	}

	const notes = [
		lotNote,
		row.viaStandIn && row.target ? `${row.target.name}から` : null,
		// 範囲の分量（60~70g）は、多い方で引く（買い物の比べ方とそろえる）。
		row.need.range ? `${row.need.amountText}の多い方で引いています` : null,
	].filter((note) => note !== null);

	return { amount, note: notes.length > 0 ? notes.join("。") : null };
}

// 本人が選ぶまで引かない材料の知らせ。
export function describeChoice(row: RecipeConsumptionRow): string {
	const names = row.alternatives
		.filter((alternative) => !alternative.isOwn)
		.map((alternative) => alternative.name)
		.join("、");

	return `まだ引いていません（${names}の在庫で足ります）`;
}

// 選ぶボタンの文。
export function describeAlternative(
	alternative: RecipeConsumptionAlternative,
): string {
	return `${alternative.name}${alternative.isOwn ? "のある分だけ" : ""}を引く（${formatStockAmountWithUnit(alternative.deduct, alternative.stockUnitCode, alternative.stockUnitLabel)}）`;
}
