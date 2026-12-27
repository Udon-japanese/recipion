import { describe, expect, it } from "vitest";
import {
	applyCompletion,
	complete,
	stores,
} from "../../../../shared-data/test-cases/shopping-bulk-add.json";
import {
	applyShoppingMemoCompletion,
	getShoppingMemoCompletion,
} from "./get-shopping-memo-completion";

describe("getShoppingMemoCompletion（アプリと共通のデータ）", () => {
	it.each(complete)("$title", ({ before, after, isComposing, ...expected }) => {
		const completion = getShoppingMemoCompletion(
			before + after,
			before.length,
			stores,
			{ includeExact: isComposing },
		);
		const labels = completion?.items.map((item) => item.label) ?? [];

		expect(labels).toEqual(expect.arrayContaining(expected.contains));

		for (const label of expected.excludes) {
			expect(labels).not.toContain(label);
		}

		if (expected.exact) {
			expect(labels).toEqual(expected.exact);
		}
	});

	it.each(applyCompletion)(
		"「$label」で、書きかけの部分だけを置き換える",
		({ text, label, expected }) => {
			const completion = getShoppingMemoCompletion(text, text.length, stores);

			if (!completion) {
				throw new Error("候補がありません");
			}

			const index = completion.items.findIndex((item) => item.label === label);

			expect(applyShoppingMemoCompletion(text, completion, index)).toEqual({
				text: expected,
				caret: expected.length,
			});
		},
	);
});
