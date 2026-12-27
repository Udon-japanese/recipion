import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import {
	type IngredientDictionary,
	toCanonicalIngredientName,
} from "#/features/ingredients/domain/ingredient-dictionary";
import { normalizeIngredientName } from "#/features/ingredients/domain/normalize-ingredient-name";
import type { ItemCategoryId } from "#/features/item-category/domain/item-category";
import {
	type ExpiryEstimateLevel,
	estimateLotExpiry,
} from "./estimate-lot-expiry";
import { storageForCategory } from "./inventory-category";
import type {
	InventoryExpiryKind,
	InventoryExpirySource,
	InventoryStorage,
} from "./inventory-lot";

// 期限の入力欄の値（日付の空は、入力なし）。
export type ExpiryFieldsValue = {
	expiresOn: string;
	expiryKind: InventoryExpiryKind | "";
	storage: InventoryStorage | "";
	// 日付の出所。estimated は、自動の目安（「約」と表示する）。ユーザーが日付を直すと entered になる。
	expirySource: "entered" | "estimated" | "";
};

export const emptyExpiryFields: ExpiryFieldsValue = {
	expiresOn: "",
	expiryKind: "",
	storage: "",
	expirySource: "",
};

// 日付を入れる（空は、日付なし）。目安の日付も、直したら「入力」になる。
export function withExpiryDate(
	value: ExpiryFieldsValue,
	expiresOn: string,
): ExpiryFieldsValue {
	return {
		...value,
		expiresOn,
		expirySource: expiresOn === "" ? "" : "entered",
	};
}

// ユーザーが決めた、この食材の期限の種類と初期の保存方法。
export type IngredientExpiryDefaults = {
	expiryKind: InventoryExpiryKind | null;
	storage: InventoryStorage | null;
};

export type BuildExpiryPrefillInput = {
	ingredientName: string;
	// 買った日（YYYY-MM-DD）。
	acquiredOn: string;
	level: ExpiryEstimateLevel;
	// 自分の過去の入力から求めた日数（ない場合は null）。
	learnedRemainingDays: number | null;
	userDefaults: IngredientExpiryDefaults | null;
	// 買い物メモの項目・登録のカテゴリ。冷凍食品なら、冷凍で入れる。
	categoryId?: ItemCategoryId | null;
};

/**
 * 入力欄の初期値を作る。期限の種類は、ユーザーが決めたもの、なければカタログの一般的な種類を入れる
 * （日付だけ入れればよいようにする）。日付は、目安を付けられるときだけ入れ、出所は estimated にする。
 * 保存方法の欄は、空のまま（食材の初期値に従う）。カテゴリで保存方法が決まるとき（冷凍食品・日用品）だけ、それを入れる
 * （冷凍のパプリカを、カタログの冷蔵で入れない）。
 */
export function buildExpiryPrefill(
	input: BuildExpiryPrefillInput,
): ExpiryFieldsValue {
	const entry = findIngredientCatalogEntry(input.ingredientName);
	const kind = input.userDefaults?.expiryKind ?? entry?.expiry?.kind ?? null;
	const categoryStorage = storageForCategory(input.categoryId ?? null);

	const estimated = estimateLotExpiry({
		expiry: entry?.expiry,
		acquiredOn: input.acquiredOn,
		storage: categoryStorage ?? input.userDefaults?.storage ?? null,
		userExpiryKind: input.userDefaults?.expiryKind ?? null,
		learnedRemainingDays: input.learnedRemainingDays,
		level: input.level,
	});

	return {
		expiresOn: estimated?.expiresOn ?? "",
		expiryKind: estimated?.expiryKind ?? kind ?? "",
		storage: categoryStorage ?? "",
		expirySource: estimated ? "estimated" : "",
	};
}

// 入力欄の値を、サーバーに送るロットの条件にする（空の項目は、省略する）。
export function toLotInput(value: ExpiryFieldsValue): {
	expiresOn?: string;
	expiryKind?: InventoryExpiryKind;
	expirySource?: InventoryExpirySource;
	storage?: InventoryStorage;
} {
	return {
		...(value.expiresOn !== ""
			? {
					expiresOn: value.expiresOn,
					expirySource:
						value.expirySource === "" ? "entered" : value.expirySource,
				}
			: {}),
		// 日付がないときの期限の種類は、「なし」だけが意味を持つ（種類だけを送っても、保存されない）。
		...(value.expiryKind !== "" &&
		(value.expiresOn !== "" || value.expiryKind === "none")
			? { expiryKind: value.expiryKind }
			: {}),
		...(value.storage !== "" ? { storage: value.storage } : {}),
	};
}

// 在庫の食材の一覧から、名前（別名を含む）が同じ食材を探す。
// 「作った」で入れたできあがり（作り置き）は、同じ名前の材料とは別物なので、探さない。
// dictionary：ユーザーの食材辞書。あれば、両方の名前を辞書の代表の名前にしてから比べる（自分で足した呼び名でも当たる）。
export function findInventoryItemByName<
	T extends { name: string; sourceRecipePublicId?: string },
>(
	items: readonly T[],
	ingredientName: string,
	dictionary?: IngredientDictionary,
): T | undefined {
	const name = toCanonicalIngredientName(ingredientName, dictionary);
	const catalogId = findIngredientCatalogEntry(name)?.id;
	const normalizedName = normalizeIngredientName(name);

	return items.find((item) => {
		if (item.sourceRecipePublicId !== undefined) {
			return false;
		}

		const itemName = toCanonicalIngredientName(item.name, dictionary);
		const itemCatalogId = findIngredientCatalogEntry(itemName)?.id;

		return catalogId !== undefined && itemCatalogId !== undefined
			? catalogId === itemCatalogId
			: normalizeIngredientName(itemName) === normalizedName;
	});
}
