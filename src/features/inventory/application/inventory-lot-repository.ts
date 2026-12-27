import type * as v from "valibot";
import type {
	InventoryExpiryKind,
	InventoryExpirySource,
	InventoryLotPurchaseUnit,
	InventoryStorage,
} from "../domain/inventory-lot";
import type { updateInventoryLotResultSchema } from "./inventory-list-item-schema";

export type UpdateInventoryLotCommand = {
	lotId: string;
	// 期限の日付（YYYY-MM-DD）。null は、期限を消す。出所は、日付があれば「入力」になる。
	expiresOn: string | null;
	// 日付の出所。省略は「入力」（日付があるとき）。自動の目安を、そのまま保存するときは、estimated。
	expirySource?: InventoryExpirySource | null;
	expiryKind: InventoryExpiryKind | null;
	storage: InventoryStorage | null;
	// true のとき、この期限の種類と保存方法を、食材の初期値にも保存する。
	saveAsIngredientDefault: boolean;
	// ロットの換算（1個＝110g など）。省略は、そのまま。null は、換算を消す。
	purchaseUnit?: InventoryLotPurchaseUnit | null;
};

export type UpdateInventoryLotResult = v.InferOutput<
	typeof updateInventoryLotResultSchema
>;

export interface InventoryLotRepository {
	updateLot(
		command: UpdateInventoryLotCommand,
	): Promise<UpdateInventoryLotResult>;
}
