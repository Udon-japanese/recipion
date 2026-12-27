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
const storeA = createShoppingStore("スーパーA", 0, now, "store-a");
const storeB = createShoppingStore("ドラッグB", 1, now, "store-b");

function item(name: string, storeId: string | null, sortOrder: number) {
	return createShoppingItem({ name, storeId }, now, sortOrder);
}

// アプリ（Kotlin）も、同じデータで確かめる。
describe("groupShoppingByStore", () => {
	it.each(groupByStore)(
		"$title",
		({ stores, currentStore, items, expected }) => {
			const groups = groupShoppingByStore(
				items
					.filter((entry) => isForCurrentStore(entry.store, currentStore))
					.map((entry, index) => item(entry.name, entry.store, index)),
				[],
				// 店の順番は、渡す順ではなく sortOrder で決まる。
				stores
					.map((name, index) => createShoppingStore(name, index, now, name))
					.reverse(),
			);

			expect(
				groups.map((group) => ({
					store: group.store?.name ?? null,
					items: group.items.map((entry) => entry.name),
				})),
			).toEqual(expected);
		},
	);
});

describe("groupShoppingByStore（条件つきのメモ）", () => {
	const branch = (id: string) =>
		createShoppingBranch({ condition: "売っていたら" }, 0, now, id);

	it("条件つきのメモは、条件の材料の店に入る。項目のない店でも、条件つきのメモがあれば出す", () => {
		const groups = groupShoppingByStore(
			[item("卵", "store-a", 0)],
			[
				{ branch: branch("b1"), storeId: "store-b" },
				{ branch: branch("b2"), storeId: null },
				{ branch: branch("b3"), storeId: "store-a" },
			],
			[storeA, storeB],
		);

		expect(
			groups.map((group) => [
				group.store?.name ?? "どこでも",
				group.items.length,
				group.branches.map((entry) => entry.id),
			]),
		).toEqual([
			["スーパーA", 1, ["b3"]],
			["ドラッグB", 0, ["b1"]],
			["どこでも", 0, ["b2"]],
		]);
	});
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
