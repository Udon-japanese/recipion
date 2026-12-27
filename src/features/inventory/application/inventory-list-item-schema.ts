import * as v from "valibot";
import { dishPlacementSchema } from "#/features/dish-art/domain/dish-cover";
import { itemCategoryIdSchema } from "#/features/item-category/domain/item-category";
import type {
	InventoryLot,
	InventoryLotPurchaseUnit,
} from "../domain/inventory-lot";
import { inventoryTrackingModeSchema } from "../domain/inventory-tracking-mode";
import { inventoryUnitCodeSchema } from "../domain/inventory-unit";
import { expiryKindSchema, storageSchema } from "./inventory-lot-input";

// 在庫の一覧と、増減の応答の形（API の契約。アプリの型は、ここから作る）。

export const inventoryLotPurchaseUnitSchema = v.object({
	label: v.string(),
	quantity: v.number(),
	quantityUnitLabel: v.string(),
}) satisfies v.GenericSchema<InventoryLotPurchaseUnit>;

export const inventoryLotSchema = v.object({
	id: v.string(),
	quantity: v.number(),
	acquiredOn: v.string(),
	storage: v.nullable(storageSchema),
	expiresOn: v.nullable(v.string()),
	expiryKind: v.nullable(expiryKindSchema),
	expirySource: v.nullable(v.picklist(["entered", "estimated"])),
	purchaseUnit: v.nullable(inventoryLotPurchaseUnitSchema),
	createdAt: v.string(),
}) satisfies v.GenericSchema<InventoryLot>;

export const inventoryListItemSchema = v.object({
	inventoryItemId: v.string(),
	ingredientId: v.string(),
	// 食材の名前（レシピとの突き合わせは、これで行う）。
	name: v.string(),
	// ユーザーが付けた呼び名（在庫の一覧に出す。空は、食材の名前のまま）。
	displayName: v.nullable(v.string()),
	// ユーザーが組み立てた絵（null は、名前から決める絵。作り置きは、元のレシピの絵）。
	art: v.nullable(v.array(dishPlacementSchema)),
	// 保存したカテゴリ（null は未設定。画面では名前から推定する）。
	categoryId: v.nullable(itemCategoryIdSchema),
	// ロットの数量の合計。
	quantity: v.number(),
	// 在庫のあるロット（期限の早い順）。
	lots: v.array(inventoryLotSchema),
	stockUnitCode: inventoryUnitCodeSchema,
	stockUnitLabel: v.string(),
	trackingMode: inventoryTrackingModeSchema,
	// ユーザーが決めた、この食材の期限の種類と初期の保存方法（空は、決めていない）。
	defaultExpiryKind: v.nullable(expiryKindSchema),
	defaultStorage: v.nullable(storageSchema),
	// 「作った」で入れた、できあがり（作り置き）の元のレシピ。ふつうの食材は、なし。名前での突き合わせの対象にしない。
	sourceRecipePublicId: v.optional(v.string()),
	// 作り置きの元のレシピに付けた絵（付けていなければ、なし）。在庫の絵に使う。
	sourceRecipeCover: v.optional(v.array(dishPlacementSchema)),
	updatedAt: v.string(),
});

export const inventoryAdjustmentResultSchema = v.object({
	status: v.picklist(["applied", "already-applied"]),
	transactionId: v.string(),
	// 食材の数量（ロットの合計）。
	quantity: v.number(),
	// 操作後の、在庫のあるロット（期限の早い順）。
	lots: v.array(inventoryLotSchema),
});

const stockAfterSchema = v.pick(inventoryListItemSchema, [
	"inventoryItemId",
	"quantity",
	"lots",
]);

// 「つくった！」で引いた分を戻した応答。
export const undoRecipeConsumptionResultSchema = v.object({
	// undone: 戻した / already-undone: 対象は、すべて戻してある / nothing-to-undo: 戻す履歴がない。
	status: v.picklist(["undone", "already-undone", "nothing-to-undo"]),
	// 戻した食材の、操作後の数量とロット（キャッシュの更新に使う）。
	items: v.array(stockAfterSchema),
	// 入れたできあがり（作り置き）のうち、すでに使っていて、取り消せなかった量（回分）。なければ 0。
	unreturnedProduction: v.number(),
});

// 「つくった！」で引いた量を直した応答。
export const correctRecipeConsumptionResultSchema = v.object({
	status: v.picklist(["applied", "already-applied"]),
	// 直したあとの、この操作で引いた量（在庫の単位）。
	consumedQuantity: v.number(),
	// 食材の、操作後の数量とロット（キャッシュの更新に使う）。
	...v.pick(inventoryListItemSchema, ["quantity", "lots"]).entries,
});

// できあがり（作り置き）を在庫に入れた応答。
export const stockMadeRecipeResultSchema = v.object({
	...inventoryAdjustmentResultSchema.entries,
	inventoryItemId: v.string(),
});

// 食材を変える操作の応答。一覧の項目のうち、変わる欄だけを返す（量は、変えたあとのロットの合計）。
export const renameInventoryItemResultSchema = v.pick(inventoryListItemSchema, [
	"inventoryItemId",
	"displayName",
]);

export const setInventoryItemCategoryResultSchema = v.pick(
	inventoryListItemSchema,
	["inventoryItemId", "categoryId"],
);

export const changeInventoryTrackingModeResultSchema = v.pick(
	inventoryListItemSchema,
	["inventoryItemId", "trackingMode", "quantity", "lots"],
);

export const changeStockUnitResultSchema = v.pick(inventoryListItemSchema, [
	"inventoryItemId",
	"stockUnitCode",
	"stockUnitLabel",
	"quantity",
	"lots",
]);

export const updateInventoryLotResultSchema = v.pick(inventoryListItemSchema, [
	"inventoryItemId",
	"quantity",
	"lots",
	"defaultExpiryKind",
	"defaultStorage",
]);
