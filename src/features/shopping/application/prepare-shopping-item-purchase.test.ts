import * as v from "valibot";
import { describe, expect, it } from "vitest";
import { parseRecordInventoryPurchaseInput } from "#/features/inventory/application/record-inventory-purchase-input";
import {
	buildExpiryPrefill,
	toLotInput,
} from "#/features/inventory/domain/build-expiry-prefill";
import { toDateString } from "#/features/inventory/domain/inventory-lot";
import { defaultExpiryEstimateLevel } from "#/features/inventory/infrastructure/expiry-estimate-level-storage";
import { itemCategoryIdSchema } from "#/features/item-category/domain/item-category";
import { buildShoppingItem } from "#/test/builders/build-shopping-item";
import { payload } from "../../../../shared-data/test-cases/inventory-purchase.json";
import { resolveInventoryConversion } from "../domain/infer-inventory-conversion";
import {
	createShoppingItem,
	toggleShoppingItem,
} from "../domain/shopping-item";
import { prepareShoppingItemPurchase } from "./prepare-shopping-item-purchase";

// アプリ（Kotlin）も、同じデータで確かめる。送る中身は、サーバーの入力の確認も通す。
describe("在庫へ送る中身（期限の目安つき）", () => {
	it.each(payload)(
		"$title",
		({ name, quantity, unitLabel, categoryId, now, expected }) => {
			const at = new Date(now);
			const category = v.parse(v.nullable(itemCategoryIdSchema), categoryId);
			const item = buildShoppingItem({
				id: "00000000-0000-4000-8000-000000000001",
				name,
				quantity,
				unitLabel,
				categoryId: category,
				status: "checked",
			});
			const { outboxEntry } = prepareShoppingItemPurchase(
				{ ...item, inventoryConversion: resolveInventoryConversion(item) },
				"guest",
				at,
				"00000000-0000-4000-8000-000000000002",
				toLotInput(
					buildExpiryPrefill({
						ingredientName: name,
						acquiredOn: toDateString(at),
						level: defaultExpiryEstimateLevel,
						learnedRemainingDays: null,
						userDefaults: null,
						categoryId: category,
					}),
				),
			);

			expect(outboxEntry.payload).toEqual(expected);
			expect(parseRecordInventoryPurchaseInput(expected)).toEqual(expected);
		},
	);
});

describe("prepareShoppingItemPurchase", () => {
	it("チェック済み商品を購入済みにして在庫反映待ちを作る（メモのカテゴリも在庫に渡す）", () => {
		const item = toggleShoppingItem(
			createShoppingItem({
				name: "ホットケーキミックス",
				quantity: 2,
				unitLabel: "袋",
				categoryId: "snacks",
				inventoryConversion: {
					inputUnitCode: "bag",
					stockUnitCode: "g",
					stockUnitLabel: "g",
					stockQuantityPerInputUnit: 200,
					trackingMode: "estimated",
				},
			}),
		);

		const now = new Date("2026-09-22T18:00:00.000Z");

		const result = prepareShoppingItemPurchase(
			item,
			"guest",
			now,
			"transaction-id",
		);

		expect(result.purchasedItem).toEqual({
			...item,
			status: "purchased",
			updatedAt: "2026-09-22T18:00:00.000Z",
		});

		expect(result.outboxEntry).toEqual({
			id: "transaction-id",
			ownerScope: "guest",
			status: "pending",
			payload: {
				transactionId: "transaction-id",
				shoppingItemId: item.id,
				ingredientName: "ホットケーキミックス",
				inputQuantity: 2,
				inputUnitCode: "bag",
				stockUnitCode: "g",
				stockUnitLabel: "g",
				stockQuantityPerInputUnit: 200,
				trackingMode: "estimated",
				categoryId: "snacks",
				// 日本時間では 9/23（UTC の 9/22 18:00）。
				lot: { acquiredOn: "2026-09-23" },
			},
			attemptCount: 0,
			lastAttemptAt: null,
			lastError: null,
			createdAt: "2026-09-22T18:00:00.000Z",
			updatedAt: "2026-09-22T18:00:00.000Z",
		});
	});

	it("購入確定のときに入力した期限・保存方法を、買った日と一緒に記録する", () => {
		const item = toggleShoppingItem(
			createShoppingItem({
				name: "鶏もも肉",
				quantity: 1,
				unitLabel: "パック",
				inventoryConversion: {
					inputUnitCode: "pack",
					stockUnitCode: "g",
					stockUnitLabel: "g",
					stockQuantityPerInputUnit: 300,
					trackingMode: "estimated",
				},
			}),
		);

		const result = prepareShoppingItemPurchase(
			item,
			"guest",
			new Date("2026-10-05T03:00:00.000Z"),
			"transaction-id",
			{ expiresOn: "2026-10-08", expiryKind: "use-by", storage: "fridge" },
		);

		expect(result.outboxEntry.payload.lot).toEqual({
			acquiredOn: "2026-10-05",
			expiresOn: "2026-10-08",
			expiryKind: "use-by",
			storage: "fridge",
		});
	});

	it("在庫換算がない商品は購入確定を準備しない", () => {
		const item = toggleShoppingItem(
			createShoppingItem({
				name: "謎の商品",
			}),
		);

		expect(() =>
			prepareShoppingItemPurchase(item, "guest", new Date(), "transaction-id"),
		).toThrow("謎の商品の在庫換算を設定してください");
	});

	it("未チェックの商品は購入確定を準備しない", () => {
		const item = createShoppingItem({
			name: "卵",
			quantity: 6,
			unitLabel: "個",
			inventoryConversion: {
				inputUnitCode: "count",
				stockUnitCode: "count",
				stockUnitLabel: "個",
				stockQuantityPerInputUnit: 1,
				trackingMode: "exact",
			},
		});

		expect(() =>
			prepareShoppingItemPurchase(item, "guest", new Date(), "transaction-id"),
		).toThrow("チェック済みの商品だけ購入確定できます");
	});
});
