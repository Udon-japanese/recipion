import { UserFacingError } from "#/errors/user-facing-error";
import type { ItemCategoryId } from "#/features/item-category/domain/item-category";
import type { InventoryLotInput } from "../domain/inventory-lot";
import {
	type PurchaseStockQuantity,
	toPurchaseStockQuantity,
} from "../domain/purchase-stock-quantity";
import type { CreateIngredientRegistrationInput } from "./create-ingredient-registration";
import type {
	InventoryAdjustmentRepository,
	InventoryAdjustmentRepositoryResult,
} from "./inventory-adjustment-repository";
import type { InventoryItemManagementRepository } from "./inventory-item-management-repository";
import type {
	InventoryItemResolver,
	ResolvedInventoryItem,
} from "./inventory-item-resolver";

export type RecordInventoryPurchaseInput = CreateIngredientRegistrationInput & {
	transactionId: string;
	shoppingItemId: string;
	inputQuantity: number;
	inputUnitCode: string;
	stockQuantityPerInputUnit: number;
	categoryId?: ItemCategoryId | null;
	lot?: InventoryLotInput;
};

export type RecordInventoryPurchaseDependencies = {
	inventoryItemResolver: InventoryItemResolver;
	inventoryAdjustmentRepository: InventoryAdjustmentRepository;
	inventoryItemManagementRepository: Pick<
		InventoryItemManagementRepository,
		"changeStockUnit"
	>;
};

export async function recordInventoryPurchase(
	input: RecordInventoryPurchaseInput,
	dependencies: RecordInventoryPurchaseDependencies,
): Promise<InventoryAdjustmentRepositoryResult> {
	const resolvedInventoryItem =
		await dependencies.inventoryItemResolver.resolveOrCreateInventoryItem({
			ingredientName: input.ingredientName,
			stockUnitCode: input.stockUnitCode,
			stockUnitLabel: input.stockUnitLabel,
			trackingMode: input.trackingMode,
			categoryId: input.categoryId,
		});

	const quantity =
		toPurchaseStockQuantity(input, resolvedInventoryItem) ??
		(await switchEmptyItemToPurchaseUnit(
			input,
			resolvedInventoryItem,
			dependencies,
		));

	return dependencies.inventoryAdjustmentRepository.applyAdjustment({
		transactionId: input.transactionId,
		inventoryItemId: resolvedInventoryItem.inventoryItemId,
		inputQuantity: quantity.inputQuantity,
		inputUnitCode: quantity.inputUnitCode,
		stockQuantityPerInputUnit: quantity.stockQuantityPerInputUnit,
		operation: "increase",
		reason: "purchase",
		sourceType: "shopping-item",
		sourceId: input.shoppingItemId,
		// ロットに、買った単位の換算（1玉＝40g、1個＝110g など）を残す。
		lot: { ...input.lot, purchaseUnit: quantity.purchaseUnit },
	});
}

// 換算できないとき：在庫が空なら、読み替える量がないので、在庫の単位を買った単位に変えて、そのまま足す
// （g で登録して使い切った食材を、本で買ったときなど）。在庫が残っていれば、数量が狂うので、足さずに失敗にする。
async function switchEmptyItemToPurchaseUnit(
	input: RecordInventoryPurchaseInput,
	resolved: ResolvedInventoryItem,
	dependencies: RecordInventoryPurchaseDependencies,
): Promise<PurchaseStockQuantity> {
	if (resolved.quantity > 0) {
		throw new UserFacingError(
			`${resolved.name}の在庫の単位（${resolved.stockUnitLabel}）に買った量を換算できません`,
			{ code: "CONFLICT" },
		);
	}

	const changed =
		await dependencies.inventoryItemManagementRepository.changeStockUnit({
			inventoryItemId: resolved.inventoryItemId,
			stockUnitCode: input.stockUnitCode,
			stockUnitLabel: input.stockUnitLabel,
		});
	const quantity = toPurchaseStockQuantity(input, { ...resolved, ...changed });

	if (quantity === null) {
		throw new Error("在庫の単位を変えたあとも、買った量を換算できません");
	}

	return quantity;
}
