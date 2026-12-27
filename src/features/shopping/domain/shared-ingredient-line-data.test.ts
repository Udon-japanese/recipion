import { describe, expect, it } from "vitest";
import { ingredientLineRules } from "#/features/ingredients/domain/parse-ingredient-line";
import { kanjiNumberRules } from "#/features/quantity/domain/kanji-numeral";
import { shoppingMemoLineRules } from "./parse-shopping-memo";

// 正規表現は、元の文字列と、大文字小文字を区別しないかを書き出す。
function toShared(_key: string, value: unknown) {
	return value instanceof RegExp
		? { source: value.source, ignoreCase: value.ignoreCase }
		: value;
}

// アプリ（Kotlin）が読むデータ。正本は TS。変えたら `nr test -u` で書き出し直す。
describe("アプリと共有する材料の行・買い物のメモの読み方", () => {
	it("書き出した単位の表と正規表現が、今の TS と合っている", async () => {
		await expect(
			`${JSON.stringify(
				{
					kanjiNumber: kanjiNumberRules,
					ingredientLine: ingredientLineRules,
					shoppingMemo: shoppingMemoLineRules,
				},
				toShared,
				"\t",
			)}\n`,
		).toMatchFileSnapshot(
			"../../../../shared-data/generated/ingredient-line.json",
		);
	});
});
