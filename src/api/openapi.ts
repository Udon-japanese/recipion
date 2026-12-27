import { resolver } from "hono-openapi";
import type * as v from "valibot";

import { apiErrorSchema } from "#/api/error-response";
import { clientMetaSchema } from "#/config/client-versions";
import type { ErrorStatus } from "#/errors/error-codes";
import { dishPlacementSchema } from "#/features/dish-art/domain/dish-cover";
import {
	inventoryAdjustmentResultSchema,
	inventoryListItemSchema,
	inventoryLotPurchaseUnitSchema,
	inventoryLotSchema,
} from "#/features/inventory/application/inventory-list-item-schema";
import {
	expiryKindSchema,
	storageSchema,
} from "#/features/inventory/application/inventory-lot-input";
import { inventoryTrackingModeSchema } from "#/features/inventory/domain/inventory-tracking-mode";
import { itemCategoryIdSchema } from "#/features/item-category/domain/item-category";
import { profileSchema } from "#/features/profile/domain/profile";
import {
	ingredientPreviewSchema,
	makeableRecipeSchema,
	publicRecipePageSchema,
	publicRecipeSummarySchema,
	recipeAuthorSchema,
	recipeCookChoiceSchema,
	recipeCookDeductionSchema,
	recipeCookEntrySchema,
	recipeCookOptionSchema,
	recipeCookPageSchema,
	recipeCookPlanSchema,
	recipeCookRowSchema,
	recipeCookSkippedSchema,
	recipeCookStatsSchema,
	recipeShoppingChoiceSchema,
	recipeShoppingNoteSchema,
	recipeShoppingPlanRowSchema,
	recipeShoppingPlanSchema,
	recipeSummarySchema,
} from "#/features/recipes/application/recipe-response-schema";
import { inventoryConversionSchema } from "#/features/shopping/domain/shopping-item";
import {
	shoppingBranchSchema,
	shoppingConversionMemorySchema,
	shoppingItemMemorySchema,
	shoppingItemSchema,
	shoppingStoreDefaultSchema,
	shoppingStoreSchema,
} from "#/features/shopping/domain/shopping-record-schemas";
import {
	shoppingPushRecordSchema,
	shoppingPushResponseSchema,
	shoppingPushResultSchema,
	shoppingSyncPageSchema,
	versionedShoppingRecordSchema,
} from "#/features/shopping/domain/shopping-sync-push";
import { shoppingSyncRecordSchema } from "#/features/shopping/domain/shopping-sync-record";

// 契約（OpenAPI）の部品の名前。ここにあるスキーマは、契約の components.schemas に、この名前で出る
// （名前がないと、使う場所ごとに展開され、Kotlin の型の名前も長い仮の名前になる）。
const openApiDefinitions = {
	ItemCategoryId: itemCategoryIdSchema,
	InventoryTrackingMode: inventoryTrackingModeSchema,
	InventoryConversion: inventoryConversionSchema,
	InventoryStorage: storageSchema,
	InventoryExpiryKind: expiryKindSchema,
	InventoryLotPurchaseUnit: inventoryLotPurchaseUnitSchema,
	InventoryLot: inventoryLotSchema,
	InventoryListItem: inventoryListItemSchema,
	InventoryAdjustmentResult: inventoryAdjustmentResultSchema,
	DishPlacement: dishPlacementSchema,
	RecipeSummary: recipeSummarySchema,
	RecipeCookDeduction: recipeCookDeductionSchema,
	RecipeCookRow: recipeCookRowSchema,
	RecipeCookOption: recipeCookOptionSchema,
	RecipeCookChoice: recipeCookChoiceSchema,
	RecipeCookSkipped: recipeCookSkippedSchema,
	RecipeCookPlan: recipeCookPlanSchema,
	RecipeCookStats: recipeCookStatsSchema,
	RecipeAuthor: recipeAuthorSchema,
	RecipeCookEntry: recipeCookEntrySchema,
	RecipeCookPage: recipeCookPageSchema,
	IngredientPreview: ingredientPreviewSchema,
	PublicRecipeSummary: publicRecipeSummarySchema,
	PublicRecipePage: publicRecipePageSchema,
	MakeableRecipe: makeableRecipeSchema,
	RecipeShoppingNote: recipeShoppingNoteSchema,
	RecipeShoppingChoice: recipeShoppingChoiceSchema,
	RecipeShoppingPlanRow: recipeShoppingPlanRowSchema,
	RecipeShoppingPlan: recipeShoppingPlanSchema,
	ShoppingItem: shoppingItemSchema,
	ShoppingStore: shoppingStoreSchema,
	ShoppingBranch: shoppingBranchSchema,
	ShoppingStoreDefault: shoppingStoreDefaultSchema,
	ShoppingConversionMemory: shoppingConversionMemorySchema,
	ShoppingItemMemory: shoppingItemMemorySchema,
	ShoppingSyncRecord: shoppingSyncRecordSchema,
	ShoppingPushRecord: shoppingPushRecordSchema,
	VersionedShoppingRecord: versionedShoppingRecordSchema,
	ShoppingPushResult: shoppingPushResultSchema,
	ShoppingPushResponse: shoppingPushResponseSchema,
	ShoppingSyncPage: shoppingSyncPageSchema,
	Profile: profileSchema,
	ClientMeta: clientMetaSchema,
	ApiError: apiErrorSchema,
};

// 入力の validator と応答の resolver に、同じ名前の表を渡す（入力と応答で、同じ部品になる）。
export const openApiSchemaOptions = {
	options: { definitions: openApiDefinitions },
};

// JSON の応答の、契約の書き方（describeRoute の responses に使う）。実行時には確かめない。
export function jsonResponse(description: string, schema: v.GenericSchema) {
	return {
		description,
		content: {
			"application/json": { schema: resolver(schema, openApiSchemaOptions) },
		},
	};
}

const errorDescriptions: Record<ErrorStatus, string> = {
	400: "入力の誤り",
	401: "ログインが必要",
	403: "権限がない・停止中・ユーザーが違う",
	404: "見つからない",
	409: "先に別の変更があった",
	422: "公開できない内容",
	426: "アプリ・画面の更新が要る",
	429: "回数の上限",
	500: "内部のエラー",
};

// エラーの応答（形は、どれも ApiError）。ルートが返しうる状態を並べる。
export function errorResponses(...statuses: ErrorStatus[]) {
	return Object.fromEntries(
		statuses.map((status) => [
			status,
			jsonResponse(errorDescriptions[status], apiErrorSchema),
		]),
	);
}

// ログインして使うルートが返しうるエラー（入力の誤り・ログイン・権限とユーザーの食い違い・版・内部）。
export const sessionErrorStatuses: ErrorStatus[] = [400, 401, 403, 426, 500];
