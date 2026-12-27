import { describe, expect, it } from "vitest";
import {
	parse,
	stores,
} from "../../../../shared-data/test-cases/shopping-bulk-add.json";
import { parseShoppingMemo } from "./parse-shopping-memo";

describe("parseShoppingMemo（アプリと共通のデータ）", () => {
	it.each(parse)("$title", ({ text, expected }) => {
		const lines = parseShoppingMemo(text, stores).map(
			({ rawText: _rawText, unitless: _unitless, ...line }) => line,
		);

		expect(lines).toEqual(expected);
	});
});
