import { describe, expect, it } from "vitest";
import dayCases from "../../../../shared-data/test-cases/recipe-cook-days.json";
import dateCases from "../../../../shared-data/test-cases/recipe-dates.json";
import {
	describeRecipeDates,
	formatCookDate,
	formatRecipeCookCursor,
	groupRecipeCooksByDate,
	parseRecipeCookCursor,
	type RecipeCookEntry,
} from "./recipe-cook-log";

function entry(id: string, cookedAt: string): RecipeCookEntry {
	return {
		id,
		cookedAt,
		recipeName: id,
		publicId: id,
		cover: null,
		yieldText: "2人分",
		author: null,
	};
}

describe("groupRecipeCooksByDate・formatCookDate（アプリと共通のデータ）", () => {
	it("日本時間の日付ごとに、順番を保ってまとめる（UTC の15時が、日付の境目）", () => {
		const days = groupRecipeCooksByDate(
			dayCases.entries.map(({ id, cookedAt }) => entry(id, cookedAt)),
		);

		expect(
			days.map((day) => ({
				label: formatCookDate(day.date),
				ids: day.entries.map((item) => item.id),
			})),
		).toEqual(dayCases.days);
	});
});

describe("describeRecipeDates（アプリと共通のデータ）", () => {
	it.each(dateCases)("$title", ({ dates, expected }) => {
		expect(describeRecipeDates(dates)).toEqual(expected);
	});
});

describe("parseRecipeCookCursor", () => {
	it("データベースが返した日時の文字と ID を、そのまま往復させる", () => {
		const cursor = {
			cookedAt: "2026-11-05 10:00:00.123456+00",
			id: "0b6a2c4e-1f3d-4a5b-8c7d-9e0f1a2b3c4d",
		};

		expect(parseRecipeCookCursor(formatRecipeCookCursor(cursor))).toEqual(
			cursor,
		);
	});

	it.each([
		"",
		"2026-11-05|0b6a2c4e-1f3d-4a5b-8c7d-9e0f1a2b3c4d",
		"2026-11-05 10:00:00+00|not-a-uuid",
		"2026-11-05 10:00:00+00|0b6a2c4e-1f3d-4a5b-8c7d-9e0f1a2b3c4d'--",
	])("形の違う文字（%s）は受け付けない", (value) => {
		expect(parseRecipeCookCursor(value)).toBeNull();
	});
});
