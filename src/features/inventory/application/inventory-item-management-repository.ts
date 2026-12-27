import type * as v from "valibot";
import type { DishPlacement } from "#/features/dish-art/domain/dish-cover";
import type { ItemCategoryId } from "#/features/item-category/domain/item-category";
import type {
	changeStockUnitResultSchema,
	renameInventoryItemResultSchema,
	setInventoryItemCategoryResultSchema,
} from "./inventory-list-item-schema";

export type RenameInventoryItemCommand = {
	inventoryItemId: string;
	// 在庫の一覧に出す呼び名。null か空は、食材の名前に戻す。
	displayName: string | null;
};

export type RenameInventoryItemResult = v.InferOutput<
	typeof renameInventoryItemResultSchema
>;

export type SetInventoryItemArtCommand = {
	inventoryItemId: string;
	// 組み立てた絵。null は、名前から決める絵に戻す。
	art: DishPlacement[] | null;
};

export type SetInventoryItemArtResult = SetInventoryItemArtCommand;

export type SetInventoryItemCategoryCommand = {
	inventoryItemId: string;
	// null は未設定に戻す（画面では名前から推定する）。
	categoryId: ItemCategoryId | null;
};

export type SetInventoryItemCategoryResult = v.InferOutput<
	typeof setInventoryItemCategoryResultSchema
>;

export type ChangeStockUnitCommand = {
	inventoryItemId: string;
	stockUnitCode: "count" | "g" | "ml";
	// 在庫の単位の呼び名（個・本・玉・枚・g・ml）。
	stockUnitLabel: string;
	// ロットごとの数量（新しい単位）。ないロットは、換算した数量になる。
	// 換算できない単位に変えるときは、在庫のある全ロットの数量が必要。
	lotQuantities?: { lotId: string; quantity: number }[];
};

export type ChangeStockUnitResult = v.InferOutput<
	typeof changeStockUnitResultSchema
>;

export interface InventoryItemManagementRepository {
	// 在庫の単位を変える（食材の単位が変わり、ロットの数量は換算される）。有無だけの食材は変えられない。
	changeStockUnit(
		command: ChangeStockUnitCommand,
	): Promise<ChangeStockUnitResult>;

	// 在庫の食材を削除する（ロットと履歴も消える。食材の名前・別名は残る）。見つからなければ false。
	deleteItem(inventoryItemId: string): Promise<boolean>;

	// 在庫の一覧に出す呼び名を変える。食材そのものは変わらない（レシピとの突き合わせは、食材の名前のまま）。
	renameItem(
		command: RenameInventoryItemCommand,
	): Promise<RenameInventoryItemResult>;

	// 在庫の絵を変える（null は、名前から決める絵に戻す）。
	setItemArt(
		command: SetInventoryItemArtCommand,
	): Promise<SetInventoryItemArtResult>;

	setItemCategory(
		command: SetInventoryItemCategoryCommand,
	): Promise<SetInventoryItemCategoryResult>;
}
