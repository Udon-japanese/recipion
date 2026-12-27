import type * as v from "valibot";
import type { inventoryListItemSchema } from "./inventory-list-item-schema";

export type InventoryListItem = v.InferOutput<typeof inventoryListItemSchema>;

export interface InventoryQueryRepository {
	list(): Promise<InventoryListItem[]>;
}
