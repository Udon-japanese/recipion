import * as v from "valibot";
import { describe, expect, it } from "vitest";
import {
	decide,
	describe as describeCases,
} from "../../../../shared-data/test-cases/shopping-branch.json";
import {
	createShoppingBranch,
	decideShoppingBranch,
	describeShoppingBranchCondition,
	maxShoppingBranchConditionLength,
	maxShoppingBranchLabelLength,
	suggestShoppingBranchSideLabel,
	updateShoppingBranch,
} from "./shopping-branch";
import { createShoppingItem } from "./shopping-item";

const now = new Date("2026-10-12T00:00:00.000Z");
const branch = createShoppingBranch(
	{ condition: "合い挽き200gが売っていたら", thenLabel: "ハンバーグ" },
	0,
	now,
	"branch-1",
);

describe("createShoppingBranch", () => {
	it("条件を整え、呼び名の空は null にし、条件が空だと拒否する", () => {
		expect(branch).toMatchObject({
			condition: "合い挽き200gが売っていたら",
			thenLabel: "ハンバーグ",
			elseLabel: null,
		});
		expect(() => createShoppingBranch({ condition: "  " }, 0)).toThrow();
	});

	// 欄ごとに、上限ちょうど（通る）と、上限＋1（止まる）。
	it.each([
		[
			"条件",
			maxShoppingBranchConditionLength,
			(text: string) => ({ condition: text }),
		],
		[
			"呼び名",
			maxShoppingBranchLabelLength,
			(text: string) => ({ condition: "安ければ", thenLabel: text }),
		],
	])(
		"%s：上限ちょうど（%i文字）は作れて、上限＋1 は拒否する",
		(_name, limit, input) => {
			expect(() =>
				createShoppingBranch(input("あ".repeat(limit)), 0),
			).not.toThrow();
			expect(() =>
				createShoppingBranch(input("あ".repeat(limit + 1)), 0),
			).toThrow();
		},
	);
});

// アプリ（Kotlin）も、同じデータで確かめる。
describe("decideShoppingBranch", () => {
	it.each(decide)("$title", ({ side, items, released, discarded }) => {
		const branchItems = items.map((entry) => ({
			...createShoppingItem(
				{ name: entry.name, storeId: "store-a" },
				now,
				entry.sortOrder,
			),
			id: entry.name,
			branchId: entry.branch,
			branchSide: v.parse(
				v.nullable(v.picklist(["condition", "then", "else"])),
				entry.side,
			),
		}));
		const decision = decideShoppingBranch(
			branchItems,
			"b1",
			v.parse(v.picklist(["then", "else"]), side),
			10,
			now,
		);

		expect(
			decision.released.map(
				({ name, sortOrder, branchId, branchSide, storeId }) => ({
					name,
					sortOrder,
					branchId,
					branchSide,
					storeId,
				}),
			),
		).toEqual(
			released.map((name, index) => ({
				name,
				sortOrder: 10 + index,
				branchId: null,
				branchSide: null,
				storeId: "store-a",
			})),
		);
		expect(new Set(decision.discardedIds)).toEqual(new Set(discarded));
	});
});

describe("describeShoppingBranchCondition", () => {
	it.each(describeCases)(
		"$expected",
		({ name, quantity, unitLabel, store, condition, expected }) => {
			expect(
				describeShoppingBranchCondition(
					name === null ? undefined : { name, quantity, unitLabel },
					store ?? undefined,
					condition,
				),
			).toBe(expected);
		},
	);
});

describe("suggestShoppingBranchSideLabel", () => {
	it("呼び名が空の側だけ、名前を提案する。あれば提案しない", () => {
		expect(suggestShoppingBranchSideLabel(branch, "else", "カレー")).toBe(
			"カレー",
		);
		expect(suggestShoppingBranchSideLabel(branch, "then", "カレー")).toBeNull();
	});

	it("前後の空白を除き、長すぎる名前は切り詰め、空の名前は提案しない", () => {
		expect(suggestShoppingBranchSideLabel(branch, "else", "  カレー  ")).toBe(
			"カレー",
		);
		expect(
			suggestShoppingBranchSideLabel(
				branch,
				"else",
				"あ".repeat(maxShoppingBranchLabelLength + 1),
			),
		).toHaveLength(maxShoppingBranchLabelLength);
		expect(suggestShoppingBranchSideLabel(branch, "else", "   ")).toBeNull();
	});
});

describe("updateShoppingBranch", () => {
	it("条件と呼び名を直す。呼び名が空なら、なしにする。ほかの値は、変えない", () => {
		const updated = updateShoppingBranch(branch, {
			condition: "安ければ",
			thenLabel: "",
			elseLabel: "チキン南蛮",
		});

		expect(updated).toEqual({
			...branch,
			condition: "安ければ",
			thenLabel: null,
			elseLabel: "チキン南蛮",
		});
	});

	it("条件が空なら、拒否する", () => {
		expect(() => updateShoppingBranch(branch, { condition: " " })).toThrow();
	});
});
