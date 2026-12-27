import type { ReactElement } from "react";
import * as v from "valibot";
import { describe, expect, it } from "vitest";
import { iconDefinitions } from "#/components/icon/icon-definitions";
import cases from "../../../../shared-data/test-cases/inventory-list.json";
import { inventoryListItemSchema } from "../application/inventory-list-item-schema";
import { arrangeInventory } from "./arrange-inventory";
import {
	describeInventoryTile,
	describeUseSoonTile,
	spokenUnits,
} from "./describe-inventory-tile";
import { expiryKindLabels, storageLabels } from "./expiry-labels";
import {
	buildInventoryFridge,
	expiryBadgeTexts,
	expiryLevels,
	hideOutOfStockTiles,
	inventoryZones,
} from "./inventory-fridge";
import {
	addedGroups,
	expiryGroups,
	inventoryGroupByOptions,
	kanaRows,
	noCategoryGroup,
	noExpiryGroup,
	notStockedGroup,
	otherKana,
	useSoonLimit,
} from "./inventory-grouping";

const directory = "../../../../shared-data/generated";

function toJsonFile(value: unknown): string {
	return `${JSON.stringify(value, null, "\t")}\n`;
}

// アプリ（Kotlin）が読むデータ。正本は TS。変えたら `nr test -u` で書き出し直す。
describe("アプリと共有する在庫の一覧のデータ", () => {
	it("書き出した場所・グループ・札が、今の TS と合っている", async () => {
		await expect(
			toJsonFile({
				zones: inventoryZones.map(({ id, label }) => ({ id, label })),
				groupByOptions: inventoryGroupByOptions,
				expiryGroups,
				noExpiryGroup,
				addedGroups,
				notStockedGroup,
				kanaRows: kanaRows.map(([label, characters]) => ({
					label,
					characters,
				})),
				otherKana,
				noCategoryGroup,
				useSoonLimit,
				expiryLevels,
				expiryBadgeTexts,
				expiryKindLabels,
				storageLabels,
				spokenUnits,
			}),
		).toMatchFileSnapshot(`${directory}/inventory-list.json`);
	});

	it("書き出したアイコンが、今の TS と合っている", async () => {
		// アプリで使うもの（どれも、1つの path の線の絵）。
		const names = [
			"shopping-bag",
			"inventory-box",
			"book",
			"chevron-down",
			"arrow-up-right",
		] as const;
		const paths = names.map((name) => {
			const { content } = iconDefinitions[name];
			const { d } = (content as ReactElement<{ d: string }>).props;

			return [name, d];
		});

		await expect(toJsonFile(Object.fromEntries(paths))).toMatchFileSnapshot(
			`${directory}/icons.json`,
		);
	});
});

describe("arrangeInventory（アプリと共通のデータ）", () => {
	const items = cases.items.map((item) =>
		v.parse(inventoryListItemSchema, {
			...cases.baseItem,
			...item,
			lots: item.lots.map((lot) => ({ ...cases.baseLot, ...lot })),
		}),
	);

	it.each(cases.arrangements)(
		"$by・「$query」・かくす=$hideEmpty",
		({ by, query, hideEmpty, expected }) => {
			const option = inventoryGroupByOptions.find(({ value }) => value === by);

			if (!option) {
				throw new Error(`知らないまとめ方です：${by}`);
			}

			const fridge = buildInventoryFridge(items, cases.today);
			const { useSoon, sections } = arrangeInventory(
				hideEmpty ? hideOutOfStockTiles(fridge, null) : fridge,
				{ query, by: option.value, today: cases.today },
			);

			expect({
				useSoon: useSoon.map(describeUseSoonTile),
				sections: sections.map(({ label, tiles }) => ({
					label,
					rows: tiles.map(describeInventoryTile),
				})),
			}).toEqual(expected);
		},
	);
});
