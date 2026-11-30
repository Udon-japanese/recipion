import { describe, expect, it } from "vitest";
import { buildShoppingItem } from "#/test/builders/build-shopping-item";
import { findUnconvertibleStockUnit } from "./stock-unit-mismatch";

const count = (label: string) => ({
	inputUnitCode: label,
	stockUnitCode: "count" as const,
	stockUnitLabel: label,
	stockQuantityPerInputUnit: 1,
	trackingMode: "estimated" as const,
});

const stocked = (
	name: string,
	stockUnitCode: "count" | "g" | "ml",
	stockUnitLabel: string,
	quantity: number,
	trackingMode: "estimated" | "presence" = "estimated",
) => ({ name, stockUnitCode, stockUnitLabel, quantity, trackingMode });

describe("findUnconvertibleStockUnit", () => {
	it.each([
		{
			title: "在庫が g で残っていて、カタログにない食材を本で買う → g で聞く",
			item: { name: "普通の唐辛子", unitLabel: "本", conversion: count("本") },
			inventory: stocked("普通の唐辛子", "g", "g", 30),
			expected: { stockUnitCode: "g", stockUnitLabel: "g" },
		},
		{
			title: "在庫が空なら聞かない（サーバーが在庫の単位を買った単位に変える）",
			item: { name: "普通の唐辛子", unitLabel: "本", conversion: count("本") },
			inventory: stocked("普通の唐辛子", "g", "g", 0),
			expected: null,
		},
		{
			title: "カタログの重さで直せるなら聞かない（大根1本 → 1000g）",
			item: { name: "大根", unitLabel: "本", conversion: count("本") },
			inventory: stocked("大根", "g", "g", 500),
			expected: null,
		},
		{
			title: "同じ単位なら聞かない",
			item: { name: "普通の唐辛子", unitLabel: "本", conversion: count("本") },
			inventory: stocked("普通の唐辛子", "count", "本", 3),
			expected: null,
		},
		{
			title: "有無だけの在庫は聞かない（量を使わない）",
			item: { name: "普通の唐辛子", unitLabel: "本", conversion: count("本") },
			inventory: stocked("普通の唐辛子", "g", "g", 1, "presence"),
			expected: null,
		},
		{
			title: "在庫にない食材は聞かない",
			item: { name: "普通の唐辛子", unitLabel: "本", conversion: count("本") },
			inventory: stocked("鷹の爪", "g", "g", 30),
			expected: null,
		},
	])("$title", ({ item, inventory, expected }) => {
		expect(
			findUnconvertibleStockUnit(
				buildShoppingItem({
					name: item.name,
					unitLabel: item.unitLabel,
					inventoryConversion: item.conversion,
				}),
				[inventory],
			),
		).toEqual(expected);
	});
});
