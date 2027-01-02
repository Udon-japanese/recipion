import type { IngredientCatalogEntry } from "../ingredient-catalog";
import { withDefaultTrackingMode } from "../ingredient-catalog-entry";
import { dairyAndEggsEntries } from "./dairy-and-eggs";
import { driedGoodsEntries } from "./dried-goods";
import { ingredientExpiryById } from "./expiry";
import { frozenVegetablesEntries } from "./frozen-vegetables";
import { fruitsEntries } from "./fruits";
import { meatAndSeafoodEntries } from "./meat-and-seafood";
import { powdersAndSpicesEntries } from "./powders-and-spices";
import { ingredientReadingById } from "./readings";
import { seasoningsEntries } from "./seasonings";
import { soyAndProcessedEntries } from "./soy-and-processed";
import { staplesEntries } from "./staples";
import { usualRetailUnitById } from "./usual-retail-units";
import { vegetablesEntries } from "./vegetables";

// 食材のカタログのデータ。全食材は網羅せず、よく使う定番と、登録したレシピに出る食材だけを入れる。
// 食材の種類ごとにファイルを分けている。食材を足すときは、その種類のファイルに足す。
// 細分化した食材（薄口醤油、赤味噌など）は、別の食材として持ち、総称（醤油、味噌など）と同じファイルに置く。
//
// 出典（2026-10 に確認）：
// - 大さじ・小さじの重さ：白ごはん.com、エスビー食品「調味料の目安重量」、イチビキ「分量の早見表」、
//   japanese-food.net（生クリーム）、味の素「ほんだし」の計量表（小さじ1＝約3g）
//   （大さじ1＝15ml、小さじ1＝5ml。重さ ÷ 体積 で密度を出した）
// - 個数ごとの重さ：味の素パーク「食材の目安量」、キッコーマン「分量のめやす」、古賀市「食材・調味料の量・重さ」、
//   デリッシュキッチン「食材の目安量」、各食材の重さを調べたサイト（生活の中のなぜ、weight-g.com など）
// - 一部の乾物・ルー・肉・缶詰・麺・野菜：ユーザー提供の換算表（2026-10-04）
// - 2027-01 に足した食材の重さ：Eatreat「食材の目安量」（eat-treat.jp/columns/1268・1279・1291。皮・殻・骨などを除いた重さ）
//
// `approximate: true` は、出典によって値が違う、個体差・商品差が大きい、または確かな出典を確認できていない値。
// 計算に使うが、画面では「約」と示す前提にする。出典を確認できなかったものは、コメントで「出典未確認」と書いている
// （密度・重さを入れず、省いたものもある）。
// 量を追わない（有無だけで管理する）食材：調味料・油・ソース・チューブ類（seasonings.ts の全部）と、
// 塩・砂糖・胡椒・スパイス・だしの素・ルー。小麦粉・米粉・片栗粉・パン粉・ホットケーキミックスは、量が多いので、量を追う。
const quantityTrackedPowderIds: ReadonlySet<string> = new Set([
	"wheat-flour",
	"medium-flour",
	"bread-flour",
	"potato-starch",
	"bread-crumbs",
	"fresh-bread-crumbs",
	"hotcake-mix",
	"rice-flour",
]);

const entriesWithoutExpiry: readonly IngredientCatalogEntry[] = [
	...dairyAndEggsEntries,
	...soyAndProcessedEntries,
	...meatAndSeafoodEntries,
	...vegetablesEntries,
	...fruitsEntries,
	...frozenVegetablesEntries,
	...staplesEntries,
	...driedGoodsEntries,
	...withDefaultTrackingMode(
		"presence",
		powdersAndSpicesEntries,
		quantityTrackedPowderIds,
	),
	...withDefaultTrackingMode("presence", seasoningsEntries),
];

// 期限の目安・読み仮名・一般的な売られ方を、食材に付ける（別のファイルで管理している）。
export const ingredientCatalogEntries: readonly IngredientCatalogEntry[] =
	entriesWithoutExpiry.map((entry) => {
		const expiry = ingredientExpiryById[entry.id];
		const reading = ingredientReadingById[entry.id];
		const usualRetailUnit = usualRetailUnitById[entry.id];

		return {
			...entry,
			...(expiry ? { expiry } : {}),
			...(reading ? { reading } : {}),
			...(usualRetailUnit ? { usualRetailUnit } : {}),
		};
	});
