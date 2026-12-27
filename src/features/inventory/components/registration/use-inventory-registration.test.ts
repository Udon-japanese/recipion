import { act, renderHook } from "@testing-library/react";
import * as v from "valibot";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
	customStockUnitValue,
	type StockUnitOption,
} from "#/features/ingredients/domain/list-stock-unit-options";
import { itemCategoryIdSchema } from "#/features/item-category/domain/item-category";
import { rememberMeasureUnit } from "#/features/quantity/infrastructure/measure-unit-preference-storage";
import shared from "../../../../../shared-data/test-cases/inventory-registration.json";
import { inventoryUnitCodeSchema } from "../../domain/inventory-unit";
import {
	type InventoryRegistration,
	useInventoryRegistration,
} from "./use-inventory-registration";

type SharedCase = {
	name: string;
	steps: (string | null)[][];
	preferredUnits?: Record<string, string | undefined>;
	existing?: {
		name: string;
		stockUnitCode: string;
		stockUnitLabel: string;
		categoryId: string;
	};
	expected: {
		units?: string[];
		allowsCustomUnit?: boolean;
		presets?: Record<string, string | undefined>;
		input?: object;
		error?: string;
	};
};

const cases: SharedCase[] = shared.cases;

function applyStep(
	registration: InventoryRegistration,
	[kind, value]: (string | null)[],
) {
	const text = value ?? "";

	switch (kind) {
		case "name":
			return registration.changeName(text);
		case "quantity":
			return registration.setInitialQuantity(text);
		case "unit": {
			const option = registration.unitSelectOptions.find(
				({ label }) => label === text,
			);

			if (!option) {
				throw new Error(`選べない単位です：${text}`);
			}

			return registration.chooseUnit(option.value);
		}
		case "customUnit":
			registration.chooseUnit(customStockUnitValue);

			return registration.setCustomUnitLabel(text);
		case "trackingMode":
			return registration.changeTrackingMode(text);
		case "category":
			return registration.chooseCategory(text);
		default:
			throw new Error(`知らない操作です：${kind}`);
	}
}

afterEach(() => localStorage.clear());

describe("在庫に追加するときの入力（アプリと共通のデータ）", () => {
	it.each(cases)(
		"$name",
		async ({ steps, preferredUnits = {}, existing, expected }) => {
			for (const [name, unit] of Object.entries(preferredUnits)) {
				rememberMeasureUnit(name, unit ?? "");
			}

			const existingItem = existing && {
				...({
					stockUnitCode: v.parse(
						inventoryUnitCodeSchema,
						existing.stockUnitCode,
					),
					stockUnitLabel: existing.stockUnitLabel,
				} satisfies StockUnitOption),
				categoryId: v.parse(itemCategoryIdSchema, existing.categoryId),
				purchaseUnits: [],
			};
			const registerInventoryItem = vi.fn().mockResolvedValue({});
			const { result } = renderHook(() =>
				useInventoryRegistration({
					registerInventoryItem,
					onRegistered: () => {},
					findExistingItem: (name) =>
						existingItem && name === existing?.name ? existingItem : null,
				}),
			);

			for (const step of steps) {
				act(() => applyStep(result.current, step));
			}

			const { current } = result;

			if (expected.units) {
				expect(current.unitSelectOptions.map(({ label }) => label)).toEqual(
					expected.units,
				);
			}

			if (expected.allowsCustomUnit !== undefined) {
				expect(current.allowsCustomUnit).toBe(expected.allowsCustomUnit);
			}

			if (expected.presets) {
				expect(
					Object.fromEntries(
						current.presetQuantities.map(({ label, quantityText }) => [
							label,
							quantityText,
						]),
					),
				).toEqual(expected.presets);
			}

			await act(async () => {
				await current.submit(current.trackingMode === "presence");
			});

			expect(result.current.errorMessage).toBe(expected.error ?? null);

			if (expected.input) {
				expect(registerInventoryItem).toHaveBeenCalledWith(
					expect.objectContaining(expected.input),
				);
			} else {
				expect(registerInventoryItem).not.toHaveBeenCalled();
			}
		},
	);
});
