import { describe, expect, it } from "vitest";
import cases from "../../../../shared-data/test-cases/quantity.json";
import {
	applyQuantityButton,
	describeQuantityButton,
	getQuantityButtons,
	getShareQuantityPresets,
	initialQuantityInput,
} from "./quantity-buttons";

// アプリ（Kotlin）と同じデータで確かめる。
describe("数量のボタン", () => {
	it.each(cases.buttons)("$unit のボタン", ({ unit, expected }) => {
		expect(getQuantityButtons(unit).map(describeQuantityButton)).toEqual(
			expected,
		);
	});

	it("端数のボタンは、値を置き換える", () => {
		expect(applyQuantityButton("5", { kind: "set", value: "1/2" })).toBe("1/2");
	});

	it.each(cases.addToInput)(
		"「$current」に $amount を足すと「$expected」（読めない値は 0 として）",
		({ current, amount, expected }) => {
			expect(applyQuantityButton(current, { kind: "add", amount })).toBe(
				expected,
			);
		},
	);

	it.each(cases.initialInput)(
		"$unit のはじめの値は「$expected」（足すボタンがある単位は空）",
		({ unit, expected }) => {
			expect(initialQuantityInput(unit)).toBe(expected);
		},
	);

	it.each(cases.shares)(
		"$available$unit の半分・1/3・1/4（端数を使う単位で、きれいな分数になる量だけ）",
		({ available, unit, expected }) => {
			expect(
				getShareQuantityPresets(available, unit).map(
					({ label, value }) => `${label}=${value}`,
				),
			).toEqual(expected);
		},
	);
});
