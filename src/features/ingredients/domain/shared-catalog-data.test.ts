import { describe, expect, it } from "vitest";
import { storageForCategory } from "#/features/inventory/domain/inventory-category";
import { householdItemNames } from "#/features/item-category/domain/household-item-names";
import { inferItemCategory } from "#/features/item-category/domain/infer-item-category";
import { itemCategories } from "#/features/item-category/domain/item-category";
import { inferCategory } from "../../../../shared-data/test-cases/shopping-item-input.json";
import { ingredientCatalogEntries } from "./ingredient-catalog-data/index";

const directory = "../../../../shared-data/generated";

// アプリ（Kotlin）が読むデータ。正本は TS（出典のコメントがあるため）。変えたら `nr test -u` で書き出し直す。
describe("アプリと共有するカタログ", () => {
	it("書き出した食材のカタログが、今の TS と合っている", async () => {
		// 差分を見やすくするため、1食材を1行にする。
		const lines = ingredientCatalogEntries.map((entry) =>
			JSON.stringify(entry),
		);

		await expect(`[\n${lines.join(",\n")}\n]\n`).toMatchFileSnapshot(
			`${directory}/ingredient-catalog.json`,
		);
	});

	it("書き出したカテゴリと日用品の名前が、今の TS と合っている", async () => {
		// storage：カテゴリから決まる、在庫の保存方法。
		const categories = itemCategories.map((category) => ({
			...category,
			storage: storageForCategory(category.id),
		}));

		await expect(
			`${JSON.stringify({ categories, householdItemNames }, null, "\t")}\n`,
		).toMatchFileSnapshot(`${directory}/item-category.json`);
	});
});

describe("inferItemCategory（アプリと共通のデータ）", () => {
	it.each(inferCategory)("「$name」→ $expected", ({ name, expected }) => {
		expect(inferItemCategory(name)).toBe(expected);
	});
});
