import type { DishPlacement } from "#/features/dish-art/domain/dish-cover";
import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import type { ItemCategoryId } from "#/features/item-category/domain/item-category";
import type { InventoryListItem } from "../application/inventory-query-repository";
import { resolveInventoryItemArt } from "./ingredient-art";
import {
	resolveInventoryItemCategory,
	storageForCategory,
} from "./inventory-category";
import {
	daysBetween,
	type InventoryExpiryKind,
	type InventoryLot,
	type InventoryStorage,
	sumLotQuantities,
} from "./inventory-lot";

// 在庫の画面（冷蔵庫）の組み立て。画面に依存しない純粋な計算だけを置く。

export type InventoryZoneId =
	"fridge" | "door" | "vegetable" | "freezer" | "table";

// 上から並べる順。机の上だけは、冷蔵庫（庫内）の外。
export const inventoryZones = [
	{ id: "fridge", label: "冷蔵室", inside: true },
	{ id: "door", label: "ドア", inside: true },
	{ id: "vegetable", label: "野菜室", inside: true },
	{ id: "freezer", label: "冷凍室", inside: true },
	{ id: "table", label: "机の上", inside: false },
] as const satisfies readonly {
	id: InventoryZoneId;
	label: string;
	inside: boolean;
}[];

export const inventoryZoneLabels: Record<InventoryZoneId, string> =
	Object.fromEntries(
		inventoryZones.map((zone) => [zone.id, zone.label]),
	) as Record<InventoryZoneId, string>;

// 期限の近さ。expired：期限切れ／soon：今日・明日／near：2〜3日後／none：何も出さない。
export type InventoryExpiryLevel = "expired" | "soon" | "near" | "none";

export type InventoryTileExpiry = {
	expiresOn: string;
	// 今日からの日数（切れは負）。
	daysLeft: number;
	level: Exclude<InventoryExpiryLevel, "none">;
	kind: InventoryExpiryKind | null;
	// 自動の目安（食材ごとの標準の日持ち）。
	approximate: boolean;
	// 「期限切れ」「今日」「明日」「3日」。
	badgeText: string;
};

export type InventoryTile = {
	// ゾーンごとに一意（ゾーンをまたぐ食材は、タイルが分かれる）。
	key: string;
	inventoryItemId: string;
	zone: InventoryZoneId;
	name: string;
	// 食材の名前（name は、ユーザーが付けた呼び名のことがある）。
	ingredientName: string;
	// 絵（作り置きは、元のレシピの絵）。
	art: readonly DishPlacement[];
	// 保存したカテゴリ、なければ名前から推定したもの。
	categoryId: ItemCategoryId | null;
	// このゾーンにある（数量が 0 より多い）ロットの数。
	lotCount: number;
	// このゾーンのロットの数量の合計。
	quantity: number;
	trackingMode: InventoryListItem["trackingMode"];
	stockUnitCode: InventoryListItem["stockUnitCode"];
	stockUnitLabel: string;
	// 有無だけの食材の「あり」。
	isPresent: boolean;
	// 数量が 0（有無だけ以外）。
	isEmpty: boolean;
	expiry: InventoryTileExpiry | null;
	// 「だいたいで管理」（波線・破線で表す）。
	approximate: boolean;
	// 並べ替えの鍵：数量が 0 より多いロットのいちばん近い期限（なければ null）と、読み仮名。
	sortExpiresOn: string | null;
	sortReading: string;
	// 入れた日時：数量が 0 より多いロットのうち、いちばん新しく入れたもの（ISO 8601。なければ null）。
	sortAddedAt: string | null;
};

export type InventoryFridgeZone = {
	id: InventoryZoneId;
	label: string;
	inside: boolean;
	tiles: InventoryTile[];
};

export type InventoryCatalogLookup = (name: string) => {
	defaultStorage: InventoryStorage | null;
	isProduce: boolean;
	reading: string | null;
} | null;

export const defaultCatalogLookup: InventoryCatalogLookup = (name) => {
	const entry = findIngredientCatalogEntry(name);

	if (!entry) {
		return null;
	}

	return {
		defaultStorage: entry.expiry?.defaultStorage ?? null,
		isProduce: entry.categoryId === "produce",
		reading: entry.reading ?? null,
	};
};

type ZoneInput = {
	trackingMode: InventoryListItem["trackingMode"];
	// ロットの保存方法 → ユーザーが決めた初期値 → カタログの初期値、の順で決めたもの。
	storage: InventoryStorage | null;
	isProduce: boolean;
};

/**
 * 食材（のロット）が入るゾーン。
 * 冷凍→冷凍室／常温→机の上／ここから冷蔵（不明も）：有無だけ→ドア／野菜・果物→野菜室／それ以外→冷蔵室。
 * ドアは冷蔵庫の中の区分なので、有無だけでも、常温・冷凍ならドアに入れない。
 */
export function assignInventoryZone(input: ZoneInput): InventoryZoneId {
	if (input.storage === "freezer") {
		return "freezer";
	}

	if (input.storage === "room") {
		return "table";
	}

	if (input.trackingMode === "presence") {
		return "door";
	}

	if (input.storage === "fridge" && input.isProduce) {
		return "vegetable";
	}

	return "fridge";
}

type FallbackStorageItem = Pick<
	InventoryListItem,
	"name" | "defaultStorage" | "categoryId"
>;

// 保存方法のないロットの保存方法：カテゴリで決まるもの（冷凍食品）→ ユーザーが決めた食材の初期値 → カタログ。
function resolveFallbackStorage(
	item: FallbackStorageItem,
	catalog: ReturnType<InventoryCatalogLookup>,
): InventoryStorage | null {
	return (
		storageForCategory(resolveInventoryItemCategory(item)) ??
		item.defaultStorage ??
		catalog?.defaultStorage ??
		null
	);
}

/**
 * ロットのゾーン。ロットの保存方法がなければ、resolveFallbackStorage の順で決める。
 */
export function getLotZone(
	item: FallbackStorageItem & Pick<InventoryListItem, "trackingMode">,
	lot: Pick<InventoryLot, "storage">,
	lookup: InventoryCatalogLookup = defaultCatalogLookup,
): InventoryZoneId {
	const catalog = lookup(item.name);

	return assignInventoryZone({
		trackingMode: item.trackingMode,
		storage: lot.storage ?? resolveFallbackStorage(item, catalog),
		isProduce: catalog?.isProduce ?? false,
	});
}

// 札の文字。
export const expiryBadgeTexts = {
	expired: "期限切れ",
	today: "今日",
	tomorrow: "明日",
	days: "{days}日",
} as const;

function expiryBadgeText(daysLeft: number): string {
	if (daysLeft < 0) {
		return expiryBadgeTexts.expired;
	}

	if (daysLeft === 0) {
		return expiryBadgeTexts.today;
	}

	if (daysLeft === 1) {
		return expiryBadgeTexts.tomorrow;
	}

	return expiryBadgeTexts.days.replace("{days}", String(daysLeft));
}

// 期限まで maxDays 日以内なら、その段階（上から順に見る）。
export const expiryLevels = [
	{ level: "expired", maxDays: -1 },
	{ level: "soon", maxDays: 1 },
	{ level: "near", maxDays: 3 },
] as const;

/**
 * 期限の近さ。今日を基準に、昨日以前＝切れ、今日・明日＝soon、2〜3日後＝near、それより先＝なし。
 */
export function getExpiryLevel(daysLeft: number): InventoryExpiryLevel {
	return (
		expiryLevels.find(({ maxDays }) => daysLeft <= maxDays)?.level ?? "none"
	);
}

// 量が 0 より多いロットのうち、いちばん近い期限。
export function findNearestExpiry(
	lots: readonly InventoryLot[],
	today: string,
): InventoryTileExpiry | null {
	let nearest: InventoryLot | null = null;

	for (const lot of lots) {
		if (lot.quantity <= 0 || lot.expiresOn === null) {
			continue;
		}

		if (nearest === null || (nearest.expiresOn ?? "") > lot.expiresOn) {
			nearest = lot;
		}
	}

	if (nearest === null || nearest.expiresOn === null) {
		return null;
	}

	const daysLeft = daysBetween(today, nearest.expiresOn);
	const level = getExpiryLevel(daysLeft);

	if (level === "none") {
		return null;
	}

	return {
		expiresOn: nearest.expiresOn,
		daysLeft,
		level,
		kind: nearest.expiryKind,
		approximate: nearest.expirySource === "estimated",
		badgeText: expiryBadgeText(daysLeft),
	};
}

// 1つの場所の中の並び：期限の近い順。有無だけ（ドア）は、読み仮名の順のまま。
export function compareTiles(a: InventoryTile, b: InventoryTile): number {
	return a.zone === "door" ? compareReading(a, b) : compareExpiry(a, b);
}

function compareReading(a: InventoryTile, b: InventoryTile): number {
	return a.sortReading.localeCompare(b.sortReading, "ja");
}

// 期限の近い順（期限なしは最後）、同じなら読み仮名の順。場所の違うものを並べるときは、こちらを使う。
export function compareExpiry(a: InventoryTile, b: InventoryTile): number {
	if (a.sortExpiresOn !== b.sortExpiresOn) {
		if (a.sortExpiresOn === null) {
			return 1;
		}

		if (b.sortExpiresOn === null) {
			return -1;
		}

		return a.sortExpiresOn < b.sortExpiresOn ? -1 : 1;
	}

	return compareReading(a, b);
}

// 並び順に使う「いちばん近い期限」は、近さの段階にかかわらず、日付で比べる。
function nearestExpiryDate(lots: readonly InventoryLot[]): string | null {
	const dates = lots.flatMap((lot) =>
		lot.quantity > 0 && lot.expiresOn !== null ? [lot.expiresOn] : [],
	);

	// 日付の文字列（YYYY-MM-DD）は、辞書順がそのまま日付の順。
	return dates.sort()[0] ?? null;
}

// 並び順に使う「いちばん新しく入れた日時」。
function latestAddedAt(lots: readonly InventoryLot[]): string | null {
	let latest: string | null = null;

	for (const lot of lots) {
		if (lot.quantity > 0 && (latest === null || lot.createdAt > latest)) {
			latest = lot.createdAt;
		}
	}

	return latest;
}

/**
 * 在庫の食材を、ゾーンごとのタイルにする。
 * - 食材は、ロットの行き先のゾーンごとにタイルになる（牛乳が冷蔵と冷凍にあれば、2枚）。
 * - ロットが一つもない食材（数量 0）は、食材の保存方法の初期値で決まるゾーンに、空のタイルで出す。
 */
export function buildInventoryFridge(
	items: readonly InventoryListItem[],
	today: string,
	lookup: InventoryCatalogLookup = defaultCatalogLookup,
): InventoryFridgeZone[] {
	const tilesByZone = new Map<InventoryZoneId, InventoryTile[]>(
		inventoryZones.map((zone) => [zone.id, []]),
	);

	for (const item of items) {
		const catalog = lookup(item.name);
		const isProduce = catalog?.isProduce ?? false;
		const fallbackStorage = resolveFallbackStorage(item, catalog);
		const name = item.displayName ?? item.name;
		const sortReading = item.displayName
			? item.displayName
			: (catalog?.reading ?? item.name);

		const stockedLots = item.lots.filter((lot) => lot.quantity > 0);
		const lotsByZone = new Map<InventoryZoneId, InventoryLot[]>();

		for (const lot of stockedLots) {
			const zone = assignInventoryZone({
				trackingMode: item.trackingMode,
				storage: lot.storage ?? fallbackStorage,
				isProduce,
			});

			lotsByZone.set(zone, [...(lotsByZone.get(zone) ?? []), lot]);
		}

		if (lotsByZone.size === 0) {
			lotsByZone.set(
				assignInventoryZone({
					trackingMode: item.trackingMode,
					storage: fallbackStorage,
					isProduce,
				}),
				[],
			);
		}

		for (const [zone, lots] of lotsByZone) {
			const quantity = sumLotQuantities(lots);
			const isPresence = item.trackingMode === "presence";

			tilesByZone.get(zone)?.push({
				key: `${item.inventoryItemId}:${zone}`,
				inventoryItemId: item.inventoryItemId,
				zone,
				name,
				ingredientName: item.name,
				art: resolveInventoryItemArt(item),
				categoryId: resolveInventoryItemCategory(item),
				lotCount: lots.length,
				quantity,
				trackingMode: item.trackingMode,
				stockUnitCode: item.stockUnitCode,
				stockUnitLabel: item.stockUnitLabel,
				isPresent: isPresence && quantity > 0,
				isEmpty: !isPresence && quantity <= 0,
				expiry: findNearestExpiry(lots, today),
				approximate: item.trackingMode === "estimated",
				sortExpiresOn: nearestExpiryDate(lots),
				sortReading,
				sortAddedAt: latestAddedAt(lots),
			});
		}
	}

	return inventoryZones.map((zone) => ({
		id: zone.id,
		label: zone.label,
		inside: zone.inside,
		tiles: (tilesByZone.get(zone.id) ?? []).sort(compareTiles),
	}));
}

// ない在庫（量が 0／数えない食材の「なし」）。
export function isOutOfStockTile(tile: InventoryTile): boolean {
	return tile.isEmpty || (tile.trackingMode === "presence" && !tile.isPresent);
}

// ない在庫を、場所ごとの一覧から除く。keepItemId の食材は、ない在庫でも残す
// （パネルで使い切った直後に、開いている食材の行が、目の前から消えないように）。
export function hideOutOfStockTiles(
	zones: readonly InventoryFridgeZone[],
	keepItemId: string | null,
): InventoryFridgeZone[] {
	return zones.map((zone) => ({
		...zone,
		tiles: zone.tiles.filter(
			(tile) => tile.inventoryItemId === keepItemId || !isOutOfStockTile(tile),
		),
	}));
}
