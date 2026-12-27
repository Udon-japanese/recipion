import { describe, expect, it } from "vitest";
import { isItemCategoryId } from "#/features/item-category/domain/item-category";
import { sortByCategory } from "../../../../shared-data/test-cases/shopping-item-input.json";
import { createShoppingItem } from "./shopping-item";
import { sortShoppingItemsByCategory } from "./shopping-item-category-order";

// アプリ（Kotlin）も、同じデータで確かめる。
describe("sortShoppingItemsByCategory", () => {
	it.each(sortByCategory)("$title", ({ direction, items, expected }) => {
		const sorted = sortShoppingItemsByCategory(
			items.map(({ name, categoryId, sortOrder }) =>
				createShoppingItem(
					{
						name,
						categoryId:
							categoryId && isItemCategoryId(categoryId) ? categoryId : null,
					},
					new Date("2026-09-21T10:00:00.000Z"),
					sortOrder,
				),
			),
			{ direction: direction === "reverse" ? "reverse" : "forward" },
		);

		expect(sorted.map((item) => item.name)).toEqual(expected);
		expect(sorted.map((item) => item.sortOrder)).toEqual(
			expected.map((_, index) => index),
		);
	});

	it("店舗固有のカテゴリ順を利用できる", () => {
		const items = [
			createShoppingItem(
				{ name: "玉ねぎ", categoryId: "produce" },
				new Date(),
				0,
			),
			createShoppingItem({ name: "卵", categoryId: "eggs" }, new Date(), 1),
		];

		expect(
			sortShoppingItemsByCategory(items, {
				categoryOrder: ["eggs", "produce"],
			}).map((item) => item.name),
		).toEqual(["卵", "玉ねぎ"]);
	});
});
