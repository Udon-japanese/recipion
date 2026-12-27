import * as v from "valibot";
import { maxStockUnitLabelLength } from "#/features/ingredients/domain/list-stock-unit-options";
import inventoryData from "../../../../shared-data/inventory.json";
import { isValidDateString } from "../domain/inventory-lot";

export const dateStringSchema = v.pipe(
	v.string(),
	v.check(isValidDateString, "日付を確認してください"),
);

export const storageSchema = v.picklist(
	["room", "fridge", "freezer"],
	"保存方法を確認してください",
);

export const expiryKindSchema = v.picklist(
	["use-by", "best-before", "none"],
	"期限の種類を確認してください",
);

// このロットを入れたときの換算（1個＝110g など）。
const { maxQuantity, errorMessages } = inventoryData.purchaseUnit;

function withMax(message: string): string {
	return message.replace("{max}", String(maxStockUnitLabelLength));
}

export const purchaseUnitSchema = v.object({
	label: v.pipe(
		v.string(),
		v.trim(),
		v.minLength(1, errorMessages.labelRequired),
		v.maxLength(maxStockUnitLabelLength, withMax(errorMessages.labelTooLong)),
	),
	quantity: v.pipe(
		v.number(),
		v.finite(errorMessages.unreadable),
		v.gtValue(0, errorMessages.unreadable),
		v.maxValue(maxQuantity, errorMessages.tooLarge),
	),
	quantityUnitLabel: v.pipe(
		v.string(),
		v.trim(),
		v.minLength(1, errorMessages.quantityUnitRequired),
		v.maxLength(
			maxStockUnitLabelLength,
			withMax(errorMessages.quantityUnitTooLong),
		),
	),
});

export const inventoryLotInputSchema = v.object({
	acquiredOn: v.optional(dateStringSchema),
	storage: v.optional(v.nullable(storageSchema)),
	expiresOn: v.optional(v.nullable(dateStringSchema)),
	expiryKind: v.optional(v.nullable(expiryKindSchema)),
	expirySource: v.optional(
		v.nullable(
			v.picklist(["entered", "estimated"], "期限の出所を確認してください"),
		),
	),
	purchaseUnit: v.optional(v.nullable(purchaseUnitSchema)),
});
