import * as v from "valibot";
import { describe, expect, it } from "vitest";
import {
	pushResults,
	records,
} from "../../../../shared-data/test-cases/shopping-sync-records.json";
import {
	shoppingPushResultSchema,
	versionedShoppingRecordSchema,
} from "./shopping-sync-push";
import { parseShoppingSyncRecord } from "./shopping-sync-record";

// アプリ（Kotlin）も同じ行と結果を読み、書き戻した形が同じになることを確かめる（null の欄・省く欄・union の読み分けを合わせる）。
describe("同期の行の形（共通のテストデータ）", () => {
	it.each(records)("$kind $id", (record) => {
		const { version: _version, ...syncRecord } = record;

		expect(parseShoppingSyncRecord(syncRecord)).toEqual(syncRecord);
		expect(v.parse(versionedShoppingRecordSchema, record)).toEqual(record);
	});

	it.each(pushResults)("push の結果 $status", (result) => {
		expect(v.parse(shoppingPushResultSchema, result)).toEqual(result);
	});
});
