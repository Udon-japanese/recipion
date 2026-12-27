import { itemCategories } from "#/features/item-category/domain/item-category";
import {
	compareExpiry,
	compareTiles,
	type InventoryTile,
	inventoryZones,
} from "./inventory-fridge";
import { daysBetween, toDateString } from "./inventory-lot";

// 在庫の一覧の「まとめ方」：場所・期限・入れた日・あいうえお・カテゴリ。
export type InventoryGroupBy =
	"zone" | "expiry" | "added" | "kana" | "category";

export type InventoryGroup = { id: string; label: string };

export const inventoryGroupByOptions: readonly {
	value: InventoryGroupBy;
	label: string;
}[] = [
	{ value: "zone", label: "場所" },
	{ value: "expiry", label: "期限" },
	{ value: "added", label: "入れた日" },
	{ value: "kana", label: "あいうえお" },
	{ value: "category", label: "カテゴリ" },
];

export const noCategoryGroup: InventoryGroup = {
	id: "none",
	label: "カテゴリなし",
};

// 日数で分けるグループ。maxDays 日以内なら入る（上から順に見る。null は、残りすべて）。
type DaysGroup = InventoryGroup & { maxDays: number | null };

// 期限までの日数。
export const expiryGroups: readonly DaysGroup[] = [
	{ id: "expired", label: "切れている", maxDays: -1 },
	{ id: "soon", label: "3日以内", maxDays: 3 },
	{ id: "week", label: "2週間以内", maxDays: 14 },
	{ id: "later", label: "それより先", maxDays: null },
];

export const noExpiryGroup: InventoryGroup = { id: "none", label: "期限なし" };

// 入れてからの日数。端末の時計がずれて「未来」に入れたことになっても、今日に入れる。
export const addedGroups: readonly DaysGroup[] = [
	{ id: "today", label: "今日", maxDays: 0 },
	{ id: "yesterday", label: "昨日", maxDays: 1 },
	{ id: "week", label: "1週間以内", maxDays: 7 },
	{ id: "earlier", label: "それより前", maxDays: null },
];

export const notStockedGroup: InventoryGroup = {
	id: "none",
	label: "在庫なし",
};

function findDaysGroup(groups: readonly DaysGroup[], days: number): string {
	return (
		groups.find(({ maxDays }) => maxDays === null || days <= maxDays)?.id ??
		"none"
	);
}

export const kanaRows = [
	["あ", "あいうえお"],
	["か", "かきくけこがぎぐげご"],
	["さ", "さしすせそざじずぜぞ"],
	["た", "たちつてとだぢづでど"],
	["な", "なにぬねの"],
	["は", "はひふへほばびぶべぼぱぴぷぺぽ"],
	["ま", "まみむめも"],
	["や", "やゆよ"],
	["ら", "らりるれろ"],
	["わ", "わをん"],
] as const;

export const otherKana = "他";

export function toHiragana(text: string): string {
	return text.replace(/[ァ-ヶ]/g, (char) =>
		String.fromCharCode(char.charCodeAt(0) - 0x60),
	);
}

function kanaRowOf(reading: string): string {
	const first = toHiragana(reading).charAt(0);

	return kanaRows.find(([, chars]) => chars.includes(first))?.[0] ?? otherKana;
}

function expiryGroupOf(tile: InventoryTile, today: string): string {
	return tile.sortExpiresOn === null
		? noExpiryGroup.id
		: findDaysGroup(expiryGroups, daysBetween(today, tile.sortExpiresOn));
}

// 入れた日（日本時間の日付）で分ける。量のあるロットがなければ「在庫なし」。
function addedGroupOf(tile: InventoryTile, today: string): string {
	return tile.sortAddedAt === null
		? notStockedGroup.id
		: findDaysGroup(
				addedGroups,
				daysBetween(toDateString(new Date(tile.sortAddedAt)), today),
			);
}

// まとめ方ごとの、グループの並び（一覧の縦タブ・チップの並び）。
export function listInventoryGroups(by: InventoryGroupBy): InventoryGroup[] {
	switch (by) {
		case "zone":
			return inventoryZones.map(({ id, label }) => ({ id, label }));
		case "expiry":
			return [...expiryGroups, noExpiryGroup];
		case "added":
			return [...addedGroups, notStockedGroup];
		case "kana":
			return [...kanaRows.map(([label]) => label), otherKana].map((label) => ({
				id: label,
				label,
			}));
		case "category":
			return [
				...itemCategories.map(({ id, label }) => ({ id, label })),
				noCategoryGroup,
			];
	}
}

// タイルが入るグループの ID。
export function inventoryGroupOf(
	tile: InventoryTile,
	by: InventoryGroupBy,
	today: string,
): string {
	switch (by) {
		case "zone":
			return tile.zone;
		case "expiry":
			return expiryGroupOf(tile, today);
		case "added":
			return addedGroupOf(tile, today);
		case "kana":
			return kanaRowOf(tile.sortReading);
		case "category":
			return tile.categoryId ?? noCategoryGroup.id;
	}
}

function compareReading(a: InventoryTile, b: InventoryTile): number {
	return toHiragana(a.sortReading).localeCompare(
		toHiragana(b.sortReading),
		"ja",
	);
}

// 新しく入れた順（入れた日時のないものは最後）、同じなら読み仮名の順。
function compareAdded(a: InventoryTile, b: InventoryTile): number {
	if (a.sortAddedAt !== b.sortAddedAt) {
		if (a.sortAddedAt === null) {
			return 1;
		}

		if (b.sortAddedAt === null) {
			return -1;
		}

		return a.sortAddedAt > b.sortAddedAt ? -1 : 1;
	}

	return compareReading(a, b);
}

// 並び：あいうえおは読み仮名の順。入れた日は、新しく入れた順。それ以外は、期限の近い順（同じなら読み仮名の順）。
export function compareTilesFor(
	by: InventoryGroupBy,
): (a: InventoryTile, b: InventoryTile) => number {
	switch (by) {
		case "kana":
			return compareReading;
		case "added":
			return compareAdded;
		case "zone":
			return compareTiles;
		default:
			return compareExpiry;
	}
}

// 「早めに使う」：期限が近い・切れた食材を、近い順に（場所が分かれた食材は、1つにまとめる）。
export const useSoonLimit = 3;

export function pickUseSoonTiles(
	tiles: readonly InventoryTile[],
): InventoryTile[] {
	const seen = new Set<string>();

	return tiles
		.filter((tile) => tile.expiry !== null)
		.sort((a, b) => (a.expiry?.daysLeft ?? 0) - (b.expiry?.daysLeft ?? 0))
		.filter((tile) => {
			if (seen.has(tile.inventoryItemId)) {
				return false;
			}

			seen.add(tile.inventoryItemId);

			return true;
		})
		.slice(0, useSoonLimit);
}
