import { describe, expect, it } from "vitest";
import {
	groupByStore,
	sameName,
} from "../../../../shared-data/test-cases/shopping-store.json";
import { createShoppingBranch } from "./shopping-branch";
import { createShoppingItem } from "./shopping-item";
import {
	createShoppingStore,
	groupShoppingByStore,
	hasShoppingStoreNamed,
	isForCurrentStore,
	maxShoppingStoreNameLength,
	toStoreDefaultKey,
} from "./shopping-store";

const now = new Date("2026-10-12T00:00:00.000Z");

function item(name: string, storeId: string | null, sortOrder: number) {
	return createShoppingItem({ name, storeId }, now, sortOrder);
}

// アプリ（Kotlin）も、同じデータで確かめる。
describe("groupShoppingByStore", () => {
	it.each(groupByStore)(
		"$title",
		({ stores, currentStore, items, branches, expected }) => {
			const groups = groupShoppingByStore(
				items
					.filter((entry) => isForCurrentStore(entry.store, currentStore))
					.map((entry, index) => item(entry.name, entry.store, index)),
				branches.map(({ name, store }) => ({
					branch: createShoppingBranch(
						{ condition: "売っていたら" },
						0,
						now,
						name,
					),
					storeId: store,
				})),
				// 店の順番は、渡す順ではなく sortOrder で決まる。
				stores
					.map((name, index) => createShoppingStore(name, index, now, name))
					.reverse(),
			);

			expect(
				groups.map((group) => ({
					store: group.store?.name ?? null,
					items: group.items.map((entry) => entry.name),
					branches: group.branches.map((entry) => entry.id),
				})),
			).toEqual(expected);
		},
	);
});

describe("店の名前とキー", () => {
	it.each(sameName)(
		"「$left」と「$right」は、同じ店か：$expected",
		({ left, right, expected }) => {
			const store = createShoppingStore(left, 0, now, "store");

			expect(hasShoppingStoreNamed([store], right)).toBe(expected);
			expect(hasShoppingStoreNamed([store], right, "store")).toBe(false);
		},
	);

	it("名前が空の店は作れず、食材名のキーは空だと作らない", () => {
		expect(() => createShoppingStore("  ", 0)).toThrow();
		expect(toStoreDefaultKey("  ")).toBeNull();
		expect(toStoreDefaultKey("卵")).toBe(toStoreDefaultKey("　卵 "));
	});

	it("店の名前は、上限ちょうどなら作れて、上限＋1 は拒否する", () => {
		expect(() =>
			createShoppingStore("あ".repeat(maxShoppingStoreNameLength), 0),
		).not.toThrow();
		expect(() =>
			createShoppingStore("あ".repeat(maxShoppingStoreNameLength + 1), 0),
		).toThrow();
	});
});
