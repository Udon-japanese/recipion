import * as v from "valibot";
import { describe, expect, it } from "vitest";

import {
	shoppingPushResponseSchema,
	shoppingSyncPageSchema,
} from "../domain/shopping-sync-push";
import { assertShoppingRecordId } from "../domain/shopping-sync-record";

// アプリは、同期の行と push の結果（union）を手で書いた型で読む。その型のテストが、この見本を読む。
// 見本は、サーバーのスキーマで確かめてから書き出す（サーバーの形が変われば、ここか、アプリのテストが落ちる）。
const sampleDirectory = "../../../../openapi/samples";

const createdAt = "2026-11-30T00:00:00.000Z";

const eggPackConversion = {
	inputUnitCode: "pack",
	stockUnitCode: "count",
	stockUnitLabel: "個",
	stockQuantityPerInputUnit: 10,
	trackingMode: "exact",
};

const liveRecords = [
	{
		kind: "item",
		id: "item-1",
		deleted: false,
		data: {
			id: "item-1",
			name: "卵",
			quantity: 1,
			unitLabel: "パック",
			inventoryConversion: eggPackConversion,
			categoryId: "eggs",
			categoryAssignment: "automatic",
			storeId: "store-1",
			branchId: null,
			branchSide: null,
			status: "pending",
			sortOrder: 0,
			createdAt,
			updatedAt: createdAt,
		},
		version: 1,
	},
	{
		kind: "store",
		id: "store-1",
		deleted: false,
		data: { id: "store-1", name: "近所のスーパー", sortOrder: 0, createdAt },
		version: 2,
	},
	{
		kind: "branch",
		id: "branch-1",
		deleted: false,
		data: {
			id: "branch-1",
			condition: "鶏もも肉が安ければ",
			thenLabel: "鶏もも肉",
			elseLabel: null,
			sortOrder: 1,
			createdAt,
		},
		version: 3,
	},
	{
		kind: "storeDefault",
		id: "卵",
		deleted: false,
		data: { nameKey: "卵", storeId: "store-1" },
		version: 4,
	},
	{
		kind: "conversionMemory",
		id: "卵\u0000パック",
		deleted: false,
		data: {
			key: "卵\u0000パック",
			nameKey: "卵",
			unitLabel: "パック",
			inventoryConversion: eggPackConversion,
			usedAt: 1,
		},
		version: 5,
	},
	{
		kind: "itemMemory",
		id: "卵",
		deleted: false,
		data: {
			nameKey: "卵",
			quantity: 1,
			unitLabel: "パック",
			categoryId: null,
			categoryAssignment: null,
			usedAt: 1,
		},
		version: 6,
	},
];

const deletedRecord = {
	kind: "store",
	id: "store-2",
	deleted: true,
	data: null,
	version: 7,
};

function toJsonFile(value: unknown): string {
	return `${JSON.stringify(value, null, 2)}\n`;
}

describe("同期の見本（アプリのテスト用）", () => {
	it("pull の見本は、6種類の行と消した行を含み、サーバーの形と合う", async () => {
		const page = v.parse(shoppingSyncPageSchema, {
			records: [...liveRecords, deletedRecord],
			cursor: 7,
			hasMore: false,
		});

		for (const record of page.records) {
			assertShoppingRecordId(record);
		}

		expect(new Set(page.records.map((record) => record.kind)).size).toBe(6);
		await expect(toJsonFile(page)).toMatchFileSnapshot(
			`${sampleDirectory}/shopping-sync-pull.json`,
		);
	});

	it("push の結果の見本は、当てた行と、生きた行・消した行との食い違いを含み、サーバーの形と合う", async () => {
		const response = v.parse(shoppingPushResponseSchema, {
			results: [
				{ status: "applied", version: 8 },
				{ status: "conflict", current: liveRecords[0] },
				{ status: "conflict", current: deletedRecord },
			],
		});

		await expect(toJsonFile(response)).toMatchFileSnapshot(
			`${sampleDirectory}/shopping-sync-push-response.json`,
		);
	});
});
