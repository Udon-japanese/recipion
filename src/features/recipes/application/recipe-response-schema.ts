import * as v from "valibot";
import { dishPlacementSchema } from "#/features/dish-art/domain/dish-cover";
import { recipeEditorDocumentSchema } from "../domain/validate-recipe-editor-document";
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
