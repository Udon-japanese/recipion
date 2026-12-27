import { describe, expect, it } from "vitest";
import { toConversionMemoryKey } from "#/test/builders/conversion-memory-key";
import { defaults as bulkAddCases } from "../../../../shared-data/test-cases/shopping-bulk-add.json";
import { parseShoppingMemo } from "./parse-shopping-memo";
import {
	applyConversionDefaults,
	catalogUsualConversion,
	describeConversionDefault,
	findConversionDefault,
	isSameConversionDefault,
	planConversionMemoryUpdate,
	type ShoppingConversionDefault,
	type ShoppingConversionDefaults,
	toConversionDefaultKey,
} from "./shopping-conversion-default";

function entry(
	name: string,
	value: ShoppingConversionDefault,
	usedAt = 1,
): ShoppingConversionDefaults {
	const nameKey = toConversionDefaultKey(name) ?? "";

	return {
		[toConversionMemoryKey(nameKey, value.unitLabel)]: {
			...value,
			nameKey,
			usedAt,
		},
	};
}

const milk: ShoppingConversionDefault = {
	unitLabel: "本",
	inventoryConversion: {
		inputUnitCode: "本",
		stockUnitCode: "ml",
		stockUnitLabel: "ml",
		stockQuantityPerInputUnit: 900,
		trackingMode: "estimated",
	},
};

describe("applyConversionDefaults（アプリと共通のデータ）", () => {
	it.each(bulkAddCases)(
		"$title",
		({ text, conversionMemories, itemMemory, expected }) => {
			const defaults = Object.assign(
				{},
				...conversionMemories.map(({ name, unitLabel, perUnit, usedAt }) =>
					entry(
						name,
						{
							unitLabel,
							inventoryConversion: {
								...milk.inventoryConversion,
								inputUnitCode: unitLabel,
								stockQuantityPerInputUnit: perUnit,
							},
						},
						usedAt,
					),
				),
			);
			const nameKey = itemMemory && toConversionDefaultKey(itemMemory.name);
			const itemMemories = nameKey
				? {
						[nameKey]: {
							nameKey,
							quantity: itemMemory.quantity,
							unitLabel: itemMemory.unitLabel,
							categoryId: null,
							categoryAssignment: null,
							usedAt: 1,
						},
					}
				: {};
			const lines = applyConversionDefaults(
				parseShoppingMemo(text, []),
				defaults,
				itemMemories,
			);

			expect(
				lines.map((line) => ({
					name: line.name,
					quantity: line.quantity,
					unitLabel: line.unitLabel,
					perUnit: line.inventoryConversion?.stockQuantityPerInputUnit ?? null,
				})),
			).toEqual(expected);
		},
	);
});

describe("記憶のキーと、いつもの単位", () => {
	it("食材名は、全角・半角・大文字小文字を同じとみなす", () => {
		expect(toConversionDefaultKey("ＡＢＣ")).toBe(
			toConversionDefaultKey("abc"),
		);
	});
});

describe("catalogUsualConversion", () => {
	it("規格を確認できていない値は、目安の印が付く", () => {
		expect(catalogUsualConversion("ティッシュ")).toBeUndefined();
		expect(
			catalogUsualConversion("豚肉")?.inventoryConversion.isApproximate,
		).toBe(true);
		expect(
			catalogUsualConversion("卵")?.inventoryConversion.isApproximate,
		).toBeUndefined();
	});
});

describe("describeConversionDefault", () => {
	it("目安の換算には「約」を付ける", () => {
		expect(
			describeConversionDefault({
				unitLabel: "パック",
				inventoryConversion: {
					...milk.inventoryConversion,
					stockQuantityPerInputUnit: 250,
					stockUnitLabel: "g",
					isApproximate: true,
				},
			}),
		).toBe("1パック＝約250g");
	});

	it.each([
		// 買う単位, 買う単位のコード, 在庫の単位のコード, 在庫の単位, 1単位が在庫でいくつか, 表示
		["g", "g", "g", "g", 1, "gのまま"],
		["個", "count", "count", "個", 1, "個のまま"],
		// 在庫の単位が枚のとき、買う単位の枚も1対1（コードは count と違うが、呼び名で同じと分かる）
		["枚", "枚", "count", "枚", 1, "枚のまま"],
		// kg・L は、在庫の g・ml に決まった倍率で入る（1kg＝1000g と書くまでもない）
		["kg", "kg", "g", "g", 1000, "gで入る"],
		["L", "l", "ml", "ml", 1000, "mlで入る"],
	] as const)(
		"書くまでもない換算（1%s）は、換算として書かない",
		(unitLabel, code, stockCode, stockLabel, perUnit, expected) => {
			expect(
				describeConversionDefault({
					unitLabel,
					inventoryConversion: {
						inputUnitCode: code,
						stockUnitCode: stockCode,
						stockUnitLabel: stockLabel,
						stockQuantityPerInputUnit: perUnit,
						trackingMode: "exact",
					},
				}),
			).toBe(expected);
		},
	);
});

describe("isSameConversionDefault", () => {
	it("同じ内容なら true。単位の表記ゆれ（全角・空白）は、同じとみなす", () => {
		expect(isSameConversionDefault(milk, { ...milk, unitLabel: " 本 " })).toBe(
			true,
		);
	});

	it("換算の量や、単位が違えば false", () => {
		expect(
			isSameConversionDefault(milk, {
				...milk,
				inventoryConversion: {
					...milk.inventoryConversion,
					stockQuantityPerInputUnit: 1000,
				},
			}),
		).toBe(false);
		expect(
			isSameConversionDefault(milk, { ...milk, unitLabel: "パック" }),
		).toBe(false);
	});
});

describe("planConversionMemoryUpdate", () => {
	const udon = toConversionDefaultKey("冷凍うどん") ?? "";
	const perUnit = (grams: number): ShoppingConversionDefault => ({
		unitLabel: "個",
		inventoryConversion: {
			inputUnitCode: "count",
			stockUnitCode: "g",
			stockUnitLabel: "g",
			stockQuantityPerInputUnit: grams,
			trackingMode: "estimated",
		},
	});
	const options = { now: 100, createKey: () => "new" };

	it("同じ食材・単位・換算があれば、その鍵のまま、使った時刻だけを新しくする", () => {
		const update = planConversionMemoryUpdate(
			{ a: { ...perUnit(200), nameKey: udon, usedAt: 1 } },
			"冷凍うどん",
			perUnit(200),
			options,
		);

		expect(update).toEqual({
			key: "a",
			entry: { ...perUnit(200), nameKey: udon, usedAt: 100 },
			removedKeys: [],
		});
	});

	it.each([
		{
			title: "同じ換算を、数量つきで覚え直すと、数量も新しくする",
			quantity: 5,
			expected: 5,
		},
		{
			title:
				"数量のない覚え直し（在庫の画面で決めた換算）では、覚えた数量のまま",
			quantity: undefined,
			expected: 3,
		},
	])("$title", ({ quantity, expected }) => {
		const update = planConversionMemoryUpdate(
			{ a: { ...perUnit(200), quantity: 3, nameKey: udon, usedAt: 1 } },
			"冷凍うどん",
			{ ...perUnit(200), ...(quantity === undefined ? {} : { quantity }) },
			options,
		);

		expect(update?.entry).toEqual({
			...perUnit(200),
			quantity: expected,
			nameKey: udon,
			usedAt: 100,
		});
	});

	it("同じ単位でも換算が違えば、新しい鍵で足す。食材ごとに2件を超えたら、古いものから消す", () => {
		const update = planConversionMemoryUpdate(
			{
				a: { ...perUnit(200), nameKey: udon, usedAt: 1 },
				b: { ...perUnit(150), unitLabel: "袋", nameKey: udon, usedAt: 2 },
				other: { ...perUnit(50), nameKey: "ほかの食材", usedAt: 0 },
			},
			"冷凍うどん",
			perUnit(110),
			options,
		);

		expect(update?.key).toBe("new");
		expect(update?.removedKeys).toEqual(["a"]);
	});

	it("名前が空なら、覚えない", () => {
		expect(
			planConversionMemoryUpdate({}, " ", perUnit(200), options),
		).toBeNull();
	});
});

describe("findConversionDefault", () => {
	it("同じ単位の記憶が複数あれば、いちばん新しく使ったものを選ぶ", () => {
		const nameKey = toConversionDefaultKey("冷凍うどん") ?? "";
		const entry = (grams: number, usedAt: number) => ({
			unitLabel: "個",
			inventoryConversion: {
				inputUnitCode: "count",
				stockUnitCode: "g" as const,
				stockUnitLabel: "g",
				stockQuantityPerInputUnit: grams,
				trackingMode: "estimated" as const,
			},
			nameKey,
			usedAt,
		});

		expect(
			findConversionDefault(
				{ a: entry(200, 1), b: entry(110, 3), c: entry(150, 2) },
				"冷凍うどん",
				"個",
			)?.inventoryConversion.stockQuantityPerInputUnit,
		).toBe(110);
	});
});
