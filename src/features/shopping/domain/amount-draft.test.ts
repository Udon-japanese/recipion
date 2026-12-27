import { describe, expect, it } from "vitest";
import { buildShoppingItem } from "#/test/builders/build-shopping-item";
import shoppingData from "../../../../shared-data/shopping.json";
import {
	amount,
	amountUnits,
	initialAmount,
} from "../../../../shared-data/test-cases/inventory-purchase.json";
import {
	buildAmountConfiguration,
	describeAmountTotal,
	initialAmountDraft,
	listUnitOptions,
	otherUnitValue,
} from "./amount-draft";

const chicken = buildShoppingItem({
	name: "鶏もも肉",
	quantity: 2,
	unitLabel: "パック",
	inventoryConversion: null,
});

describe("initialAmountDraft", () => {
	it.each(initialAmount)(
		"$name（$unitLabel）は、「$text$unit」から始める",
		({ name, unitLabel, text, unit }) => {
			const draft = initialAmountDraft(
				buildShoppingItem({ name, unitLabel, inventoryConversion: null }),
			);

			expect(draft.quantityText).toBe(text);
			expect(
				draft.unit === otherUnitValue ? draft.customUnit : draft.unit,
			).toBe(unit);
		},
	);

	it("最後に kg を選んだ食材は、kg から始める（端末の記憶を、呼び出し側が渡す）", () => {
		expect(
			initialAmountDraft(chicken, (unit) => (unit === "g" ? "kg" : unit)),
		).toMatchObject({ unit: "kg" });
	});

	it("在庫に残っている食材は、在庫の単位で聞く（在庫は g で、1本で買った、など）", () => {
		const chili = buildShoppingItem({
			name: "普通の唐辛子",
			unitLabel: "本",
			inventoryConversion: null,
		});

		expect(
			initialAmountDraft(chili, undefined, {
				stockUnitCode: "g",
				stockUnitLabel: "g",
			}),
		).toMatchObject({ quantityText: "", unit: "g" });
		expect(
			initialAmountDraft(chili, undefined, {
				stockUnitCode: "count",
				stockUnitLabel: "袋",
			}),
		).toMatchObject({ quantityText: "", unit: "袋" });
	});
});

// アプリ（Kotlin）も、同じデータで確かめる。
describe("buildAmountConfiguration / describeAmountTotal", () => {
	it.each(amount)(
		"$name $quantity$unitLabel、1つ「$text$unit」（数えない：$isPresence）",
		({
			name,
			quantity,
			unitLabel,
			text,
			unit,
			isPresence,
			total,
			error,
			expected,
		}) => {
			const item = buildShoppingItem({
				name,
				quantity,
				unitLabel,
				inventoryConversion: null,
			});
			const draft = {
				quantityText: text,
				unit: otherUnitValue,
				customUnit: unit,
				isPresence,
			};

			expect(describeAmountTotal(item, draft)).toBe(total);

			if (expected) {
				expect(buildAmountConfiguration(item, draft)).toEqual({
					quantity,
					unitLabel,
					inventoryConversion: expected,
				});
			} else {
				expect(() => buildAmountConfiguration(item, draft)).toThrow(
					error === "unitRequired"
						? shoppingData.purchaseAmount.errorMessages.unitRequired
						: shoppingData.purchaseAmount.errorMessages.quantityRequired,
				);
			}
		},
	);
});

describe("listUnitOptions", () => {
	it.each(amountUnits)("$name は $expected", ({ name, expected }) => {
		expect(
			listUnitOptions(buildShoppingItem({ name, inventoryConversion: null }))
				.map((option) => option.value)
				.filter((value) => value !== otherUnitValue),
		).toEqual(expected);
	});
});
