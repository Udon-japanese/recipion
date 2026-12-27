import * as v from "valibot";
import { dishPlacementSchema } from "#/features/dish-art/domain/dish-cover";
import { inventoryListItemSchema } from "#/features/inventory/application/inventory-list-item-schema";
import { inventoryUnitCodeSchema } from "#/features/inventory/domain/inventory-unit";
import {
	duplicateModes,
	shoppingAmountModes,
} from "../domain/plan-shopping-from-recipe";
import type {
	RecipeCookEntry,
	RecipeCookStats,
} from "../domain/recipe-cook-log";
import { recipeEditorDocumentSchema } from "../domain/validate-recipe-editor-document";
import type { RecipeCookPlan } from "./plan-recipe-cook";
import type { RecipeShoppingPlan } from "./plan-recipe-shopping";
import type { checkRecipeDraft } from "./recipe-draft";
import type { RecipeDetail, RecipeSummary } from "./recipe-repository";

// レシピの応答の形（API の契約）。

const visibilitySchema = v.picklist(["private", "unlisted", "public"]);

export const recipeSummarySchema = v.object({
	publicId: v.string(),
	name: v.string(),
	yieldText: v.string(),
	visibility: visibilitySchema,
	cover: v.nullable(v.array(dishPlacementSchema)),
	// 語の一覧を契約に書かない（語を足すと、それを知らない古いアプリが、一覧を読めなくなるため）。
	publicTags: v.array(v.string()),
	personalTags: v.array(v.string()),
	createdAt: v.string(),
}) satisfies v.GenericSchema<
	Omit<RecipeSummary, "publicTags"> & { publicTags: string[] }
>;

const recipeDetailSchema = v.object({
	...recipeEditorDocumentSchema.entries,
	publicTags: v.array(v.string()),
	publicId: v.string(),
	author: v.optional(v.object({ name: v.string(), handle: v.string() })),
	linkViews: v.array(
		v.object({
			label: v.string(),
			target: v.nullable(v.object({ publicId: v.string(), name: v.string() })),
		}),
	),
}) satisfies v.GenericSchema<
	unknown,
	Omit<RecipeDetail, "publicTags"> & { publicTags?: string[] }
>;

type CheckedRecipe = ReturnType<typeof checkRecipeDraft>;
type CheckedRecipeDraft = Omit<CheckedRecipe, "recipe"> & {
	recipe: Omit<CheckedRecipe["recipe"], "publicTags"> & {
		publicTags?: string[];
	};
};

// POST /recipes/draft/check の応答。
export const checkedRecipeDraftSchema = v.object({
	carried: v.string(),
	recipe: recipeDetailSchema,
	convertibleGroupIds: v.array(v.string()),
	unclassifiedBlocks: v.array(v.string()),
	headingYieldText: v.nullable(v.string()),
	problem: v.nullable(v.string()),
}) satisfies v.GenericSchema<unknown, CheckedRecipeDraft>;

// GET /recipes/view の応答のうち、アプリが読む欄。
export const viewableRecipeSchema = v.object({
	recipe: recipeDetailSchema,
	isOwn: v.boolean(),
	dates: v.object({
		createdAt: v.string(),
		publishedAt: v.nullable(v.string()),
		updatedAt: v.string(),
	}),
	author: v.object({ name: v.string(), handle: v.string() }),
	// もとにしたレシピ（写したレシピでなければ null）。
	parent: v.nullable(
		v.variant("status", [
			v.object({
				status: v.literal("visible"),
				publicId: v.string(),
				name: v.string(),
				authorName: v.nullable(v.string()),
				changedSections: v.array(v.string()),
			}),
			v.object({ status: v.literal("missing") }),
		]),
	),
});

// POST /recipes/linked の応答（公開 ID → レシピ）。
export const linkedRecipesSchema = v.record(v.string(), recipeDetailSchema);

export const recipeShoppingNoteSchema = v.object({
	text: v.string(),
	// 足りないことを伝える文か。
	isShort: v.boolean(),
});

export const recipeShoppingChoiceSchema = v.object({
	amountMode: v.picklist(shoppingAmountModes),
	duplicateMode: v.picklist(duplicateModes),
	action: v.picklist(["add", "update", "keep"]),
	memoItemId: v.nullable(v.string()),
	quantity: v.number(),
	unitLabel: v.nullable(v.string()),
	isRecommended: v.boolean(),
	notes: v.array(recipeShoppingNoteSchema),
});

export const recipeShoppingPlanRowSchema = v.object({
	id: v.string(),
	name: v.string(),
	amountText: v.nullable(v.string()),
	sectionTitle: v.nullable(v.string()),
	isOutOfStock: v.boolean(),
	notes: v.array(recipeShoppingNoteSchema),
	choices: v.array(recipeShoppingChoiceSchema),
});

// POST /recipes/shopping-plan の応答。
export const recipeShoppingPlanSchema = v.object({
	notices: v.array(v.string()),
	problem: v.nullable(v.string()),
	rows: v.array(recipeShoppingPlanRowSchema),
}) satisfies v.GenericSchema<RecipeShoppingPlan>;

export const recipeCookDeductionSchema = v.object({
	inventoryItemId: v.string(),
	stockUnitCode: inventoryUnitCodeSchema,
	stockUnitLabel: v.string(),
	quantity: v.number(),
	amountText: v.string(),
	note: v.nullable(v.string()),
});

export const recipeCookRowSchema = v.object({
	id: v.string(),
	name: v.string(),
	deduction: recipeCookDeductionSchema,
});

export const recipeCookOptionSchema = v.object({
	label: v.string(),
	deduction: recipeCookDeductionSchema,
});

export const recipeCookChoiceSchema = v.object({
	id: v.string(),
	name: v.string(),
	text: v.string(),
	options: v.array(recipeCookOptionSchema),
});

export const recipeCookSkippedSchema = v.object({
	label: v.string(),
	names: v.array(v.string()),
});

// POST /recipes/cook-plan の応答。
export const recipeCookPlanSchema = v.object({
	problem: v.nullable(v.string()),
	yieldText: v.string(),
	batches: v.number(),
	rows: v.array(recipeCookRowSchema),
	choices: v.array(recipeCookChoiceSchema),
	skipped: v.array(recipeCookSkippedSchema),
	stockItems: v.array(inventoryListItemSchema),
}) satisfies v.GenericSchema<RecipeCookPlan>;

export const recipeCookStatsSchema = v.object({
	count: v.number(),
	lastCookedAt: v.nullable(v.string()),
}) satisfies v.GenericSchema<RecipeCookStats>;

// 他の人のレシピの作者。
export const recipeAuthorSchema = v.object({
	name: v.string(),
	handle: v.string(),
});

// GET /recipes/cooks の応答のうち、アプリが読む欄。
export const recipeCookEntrySchema = v.object({
	id: v.string(),
	cookedAt: v.string(),
	recipeName: v.string(),
	publicId: v.nullable(v.string()),
	yieldText: v.string(),
	author: v.nullable(recipeAuthorSchema),
}) satisfies v.GenericSchema<
	Omit<RecipeCookEntry, "author" | "cover"> & {
		author: { name: string; handle: string } | null;
	}
>;

export const recipeCookPageSchema = v.object({
	entries: v.array(recipeCookEntrySchema),
	nextCursor: v.nullable(v.string()),
});

// GET /recipes/makeable の応答：在庫で作れる自分のレシピ。
export const makeableRecipeSchema = v.object({
	publicId: v.string(),
	// 行に付ける印（「冷凍で代用」）。なければ null。
	label: v.nullable(v.string()),
});

export const ingredientPreviewSchema = v.object({
	names: v.array(v.string()),
	total: v.number(),
});

// GET /recipes/public の応答のうち、アプリが読む欄。
export const publicRecipeSummarySchema = v.object({
	publicId: v.string(),
	name: v.string(),
	yieldText: v.string(),
	publicTags: v.array(v.string()),
	ingredientPreview: ingredientPreviewSchema,
	authorName: v.string(),
	authorHandle: v.string(),
});

// リンクできる他の人と、その人のレシピ（GET /recipes/linkable-users と /recipes）。
export const linkableUserSchema = v.object({
	handle: v.string(),
	name: v.string(),
});

export const linkableRecipeSchema = v.object({
	publicId: v.string(),
	name: v.string(),
	createdAt: v.string(),
	authorName: v.string(),
	authorHandle: v.string(),
});

export const publicRecipePageSchema = v.object({
	recipes: v.array(publicRecipeSummarySchema),
	nextCursor: v.nullable(v.string()),
});
