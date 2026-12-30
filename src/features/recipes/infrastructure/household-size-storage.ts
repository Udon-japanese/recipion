import * as v from "valibot";
import { storageKeys } from "#/local-storage/keys";
import { jsonStorageItem } from "#/local-storage/storage-item";
import { maxHouseholdSize, minHouseholdSize } from "../domain/household-size";

// 最後に分かった、うちの人数（householdSize の null は「設定しない」。控えがなければ、全体が null）。
export const householdSizeItem = jsonStorageItem<{
	userId: string;
	householdSize: number | null;
} | null>({
	key: storageKeys.householdSize,
	defaultValue: null,
	schema: v.object({
		userId: v.string(),
		householdSize: v.nullable(
			v.pipe(
				v.number(),
				v.integer(),
				v.minValue(minHouseholdSize),
				v.maxValue(maxHouseholdSize),
			),
		),
	}),
});
