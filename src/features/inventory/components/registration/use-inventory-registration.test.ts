import { act, renderHook } from "@testing-library/react";
import * as v from "valibot";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
	customStockUnitValue,
	type StockUnitOption,
} from "#/features/ingredients/domain/list-stock-unit-options";
import { itemCategoryIdSchema } from "#/features/item-category/domain/item-category";
import { rememberMeasureUnit } from "#/features/quantity/infrastructure/measure-unit-preference-storage";
import shared from "../../../../../shared-data/test-cases/inventory-registration.json";
import {
	expiryKindSchema,
	storageSchema,
} from "../../application/inventory-lot-input";
import { withExpiryDate } from "../../domain/build-expiry-prefill";
import {
	describePurchaseUnitInInputUnit,
	type InventoryLotPurchaseUnit,
} from "../../domain/inventory-lot";
import { inventoryUnitCodeSchema } from "../../domain/inventory-unit";
import { summarizePurchaseUnitDraft } from "../../domain/purchase-unit-draft";
import { recordExpiryHint } from "../../infrastructure/expiry-hints-storage";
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
		// 新しい順。
		purchaseUnits?: InventoryLotPurchaseUnit[];
		defaultStorage?: string;
		defaultExpiryKind?: string;
	};
	// 前に入れた期限（古い順）。
	enteredExpiries?: {
		name: string;
		acquiredOn: string;
		expiresOn: string;
		storage: string | null;
	}[];
	// 買い物メモの換算の記憶（新しい順）。
	memories?: InventoryLotPurchaseUnit[];
	expected: {
		units?: string[];
		allowsCustomUnit?: boolean;
		presets?: Record<string, string | undefined>;
		conversion?: string;
		conversionUnit?: string;
		candidates?: string[];
		input?: object;
		error?: string;
	};
};

const cases: SharedCase[] = shared.cases;

function applyStep(
	registration: InventoryRegistration,
	[kind, value, ...rest]: (string | null)[],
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
		case "expiresOn":
			return registration.changeExpiry(
				withExpiryDate(registration.expiry, text),
			);
		case "storage":
			return registration.changeExpiry({
				...registration.expiry,
				storage: v.parse(storageSchema, text),
			});
		case "expiryKind":
			return registration.changeExpiry({
				...registration.expiry,
				expiryKind: v.parse(expiryKindSchema, text),
			});
		case "conversion":
			return registration.setPurchaseUnitDraft({
				label: text,
				quantityText: rest[0] ?? "",
				quantityUnitLabel: rest[1] ?? "",
			});
		default:
			throw new Error(`知らない操作です：${kind}`);
	}
}

beforeEach(() => {
	vi.useFakeTimers({ toFake: ["Date"], now: new Date(shared.now) });
});

afterEach(() => {
	vi.useRealTimers();
	localStorage.clear();
});

describe("在庫に追加するときの入力（アプリと共通のデータ）", () => {
	it.each(cases)(
		"$name",
		async ({
			steps,
			preferredUnits = {},
			existing,
			memories = [],
			enteredExpiries = [],
			expected,
		}) => {
			for (const [name, unit] of Object.entries(preferredUnits)) {
				rememberMeasureUnit(name, unit ?? "");
			}

			for (const { name, storage, ...dates } of enteredExpiries) {
				recordExpiryHint({
					ingredientName: name,
					...dates,
					storage: storage === null ? null : v.parse(storageSchema, storage),
				});
			}

			const defaults = {
				storage: existing?.defaultStorage
					? v.parse(storageSchema, existing.defaultStorage)
					: null,
				expiryKind: existing?.defaultExpiryKind
					? v.parse(expiryKindSchema, existing.defaultExpiryKind)
					: null,
			};
			const lookupIngredientDefaults = (name: string) =>
				name === existing?.name ? defaults : null;
			const existingItem = existing && {
				...({
					stockUnitCode: v.parse(
						inventoryUnitCodeSchema,
						existing.stockUnitCode,
					),
					stockUnitLabel: existing.stockUnitLabel,
				} satisfies StockUnitOption),
				categoryId: v.parse(itemCategoryIdSchema, existing.categoryId),
				purchaseUnits: existing.purchaseUnits ?? [],
			};
			const registerInventoryItem = vi.fn().mockResolvedValue({});
			const { result } = renderHook(() =>
				useInventoryRegistration({
					registerInventoryItem,
					onRegistered: () => {},
					lookupIngredientDefaults,
					purchaseUnitMemory: {
						candidates: () => memories,
						remember: async () => {},
					},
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

			if (expected.conversion) {
				expect(
					summarizePurchaseUnitDraft(
						current.purchaseUnitDraft,
						current.stockUnit.stockUnitLabel,
					),
				).toBe(expected.conversion);
			}

			if (expected.conversionUnit) {
				expect(current.purchaseUnitDraft.quantityUnitLabel).toBe(
					expected.conversionUnit,
				);
			}

			if (expected.candidates) {
				expect(
					current.purchaseUnitCandidates.map(describePurchaseUnitInInputUnit),
				).toEqual(expected.candidates);
			}

			await act(async () => {
				await current.submit(current.trackingMode === "presence");
			});

			expect(result.current.errorMessage).toBe(expected.error ?? null);

			if (expected.input) {
				expect(registerInventoryItem).toHaveBeenCalledWith(
					expect.objectContaining(expected.input),
				);
			} else if (expected.error) {
				expect(registerInventoryItem).not.toHaveBeenCalled();
			}
		},
	);
});
