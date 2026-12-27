import { type Context, Hono } from "hono";
import { describeRoute } from "hono-openapi";
import * as v from "valibot";

import type { ResolveSession } from "#/api/middleware/session";
import {
	errorResponses,
	jsonResponse,
	sessionErrorStatuses,
} from "#/api/openapi";
import { validate } from "#/api/validate";
import { shoppingRecordLimits } from "#/features/shopping/domain/shopping-record-schemas";
import { withExpectedUserId } from "#/integrations/better-auth/expected-user";
import type { ResolvedSession } from "#/integrations/better-auth/resolve-session";
import { recipeShoppingLimits } from "../application/plan-recipe-shopping";
import { prepareRecipeForStorage } from "../application/prepare-recipe-for-storage";
import {
	checkRecipeDraft,
	checkRecipeDraftInputSchema,
	readRecipeDraft,
	recipeDraftSchema,
	saveRecipeDraftInputSchema,
} from "../application/recipe-draft";
import {
	applyParentChangesInputSchema,
	dismissComparedChangesInputSchema,
	parentChangesSchema,
} from "../application/recipe-parent-changes";
import {
	checkedRecipeDraftSchema,
	linkableRecipeSchema,
	linkableUserSchema,
	linkedRecipesSchema,
	makeableRecipeSchema,
	publicRecipePageSchema,
	recipeCookPageSchema,
	recipeCookPlanSchema,
	recipeCookStatsSchema,
	recipeShoppingPlanSchema,
	recipeSummarySchema,
	viewableRecipeSchema,
} from "../application/recipe-response-schema";
import { maxHouseholdSize, minHouseholdSize } from "../domain/household-size";
import { linkedRecipeRules } from "../domain/link-ingredient-needs";
import { maxSearchQueryLength } from "../domain/public-recipe-search";
import { isRecipeChangedElsewhereError } from "../domain/recipe-revision";
import {
	isParentChangedAgainError,
	recipeSnapshotSchema,
} from "../domain/recipe-snapshot";
import { maxRecipeYieldLength, maxWantedYield } from "../domain/recipe-yield";
import {
	INVALID_RECIPE_DOCUMENT_MESSAGE,
	recipeEditorDocumentSchema,
	validateRecipeEditorDocument,
} from "../domain/validate-recipe-editor-document";
import type { RecipeOperations } from "./recipe-operations";

export type RecipeRouteDependencies = {
	resolveSession: ResolveSession;
	createOperations: (session: ResolvedSession) => RecipeOperations;
};

const publicIdSchema = v.pipe(v.string(), v.minLength(1), v.maxLength(100));

const publicIdQuerySchema = v.object({ publicId: publicIdSchema });

// 形のあと、上限と形では書けない規則（ID の重複・引用元のあるレシピは公開できない、など）を確かめ、保存の形にする。
function toStorage(document: unknown) {
	return prepareRecipeForStorage(validateRecipeEditorDocument(document));
}

const updateRecipeInputSchema = v.object({
	publicId: publicIdSchema,
	document: recipeEditorDocumentSchema,
	// 編集を開いたときの版。null は、ほかの画面で保存されていても上書きする（本人が選んだとき）。
	expectedRevision: v.nullable(v.pipe(v.string(), v.maxLength(40))),
	// 親の変更を取り込んで保存するとき、取り込んだ親の中身。
	parentSnapshot: v.optional(recipeSnapshotSchema),
});

const forkRecipeInputSchema = v.object({
	parentPublicId: publicIdSchema,
	document: recipeEditorDocumentSchema,
});

const searchTagSchema = v.pipe(v.string(), v.maxLength(40));

const searchPublicQuerySchema = v.object({
	query: v.pipe(v.string(), v.maxLength(maxSearchQueryLength)),
	cursor: v.optional(v.pipe(v.string(), v.maxLength(100))),
	// 公開用のタグのキー（語の一覧にないものは、無視する）。
	// クエリの値は、1つなら文字列、2つ以上なら配列で届くため、どちらも配列にそろえる。
	tags: v.optional(
		v.pipe(
			v.union([searchTagSchema, v.array(searchTagSchema)]),
			v.transform((tags) => (Array.isArray(tags) ? tags : [tags])),
			v.maxLength(20),
		),
	),
});

const householdSizeInputSchema = v.object({
	householdSize: v.nullable(
		v.pipe(
			v.number(),
			v.integer(),
			v.minValue(minHouseholdSize),
			v.maxValue(maxHouseholdSize),
		),
	),
});

const householdSizeResponses = {
	200: jsonResponse(
		"うちの人数（設定していなければ null）",
		v.object({ householdSize: v.nullable(v.number()) }),
	),
	...errorResponses(...sessionErrorStatuses),
};

const passphraseResponses = {
	200: jsonResponse(
		"自分の限定公開のレシピの、パスフレーズ（限定公開でなければ null）",
		v.object({ passphrase: v.nullable(v.string()) }),
	),
	...errorResponses(...sessionErrorStatuses, 404),
};

const unlockInputSchema = v.object({
	publicId: publicIdSchema,
	passphrase: v.pipe(v.string(), v.maxLength(200)),
});

const linkedInputSchema = withExpectedUserId({
	publicIds: v.pipe(
		v.array(v.pipe(v.string(), v.maxLength(100))),
		v.maxLength(linkedRecipeRules.maxTargets),
	),
});

const amountEntries = {
	quantity: v.pipe(v.number(), v.finite()),
	unitLabel: v.nullable(v.pipe(v.string(), v.maxLength(200))),
};

// 見ているレシピと、できあがりの数（null は、レシピの量）。
const viewedRecipeEntries = {
	publicId: publicIdSchema,
	wantedYield: v.nullable(
		v.pipe(v.number(), v.gtValue(0), v.maxValue(maxWantedYield)),
	),
};

const cookPlanInputSchema = withExpectedUserId({
	...viewedRecipeEntries,
	// リンク先のレシピは、在庫のできあがり（作り置き）があれば、それから使うか。
	usesMadeStock: v.boolean(),
});

const shoppingPlanInputSchema = withExpectedUserId({
	...viewedRecipeEntries,
	memoItems: v.pipe(
		v.array(
			v.object({
				id: v.pipe(v.string(), v.maxLength(200)),
				name: v.pipe(
					v.string(),
					v.maxLength(shoppingRecordLimits.maxNameLength),
				),
				...amountEntries,
			}),
		),
		v.maxLength(recipeShoppingLimits.maxMemoItems),
	),
	usualAmounts: v.pipe(
		v.array(
			v.object({
				nameKey: v.pipe(
					v.string(),
					v.maxLength(shoppingRecordLimits.maxNameLength),
				),
				...amountEntries,
			}),
		),
		v.maxLength(recipeShoppingLimits.maxUsualAmounts),
	),
});

const linkableUsersQuerySchema = v.object({
	query: v.pipe(v.string(), v.maxLength(100)),
});

const userRecipesQuerySchema = v.object({
	handle: v.pipe(v.string(), v.minLength(1), v.maxLength(40)),
});

const dismissParentChangesInputSchema = v.object({
	publicId: publicIdSchema,
	parentSnapshot: recipeSnapshotSchema,
});

// 「つくった」の操作の印は「レシピの公開 ID:UUID」（startRecipeConsumption）。別のレシピの印は受け付けない。
const cookInputSchema = v.pipe(
	v.object({
		recipePublicId: publicIdSchema,
		sourceId: v.pipe(v.string(), v.minLength(1), v.maxLength(200)),
	}),
	v.check(
		(input) => input.sourceId.startsWith(`${input.recipePublicId}:`),
		"つくった記録の印が、レシピと合いません",
	),
);

const recordCookInputSchema = v.intersect([
	cookInputSchema,
	v.object({
		// つくった量（自分だけが見る記録。人数を変えたときは、変えたあとの量）。
		yieldText: v.pipe(
			v.string(),
			v.trim(),
			v.minLength(1),
			v.maxLength(maxRecipeYieldLength + 10),
		),
	}),
]);

// レシピの API（/api/v1/recipes）。
export function createRecipeRoutes(dependencies: RecipeRouteDependencies) {
	async function operationsFor(c: Context, expectedUserId?: string) {
		return dependencies.createOperations(
			await dependencies.resolveSession(c.req.raw.headers, { expectedUserId }),
		);
	}

	return (
		new Hono()
			// 一覧と、開いたレシピは、アプリが端末に控える（所有者の印ごと）ので、画面が思っているユーザーと違えば断る。
			.get(
				"/",
				describeRoute({
					responses: {
						200: jsonResponse(
							"自分のレシピの一覧",
							v.array(recipeSummarySchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({})),
				async (c) => {
					const { expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).list(),
						200,
					);
				},
			)
			.get("/ingredients", async (c) =>
				c.json(await (await operationsFor(c)).listIngredientSources(), 200),
			)
			.post(
				"/",
				validate(
					"json",
					recipeEditorDocumentSchema,
					INVALID_RECIPE_DOCUMENT_MESSAGE,
				),
				async (c) => {
					const recipe = toStorage(c.req.valid("json"));

					return c.json(await (await operationsFor(c)).create(recipe), 200);
				},
			)
			.get("/viewable", validate("query", publicIdQuerySchema), async (c) => {
				const { publicId } = c.req.valid("query");

				return c.json(
					await (await operationsFor(c)).getViewable(publicId),
					200,
				);
			})
			.get("/own", validate("query", publicIdQuerySchema), async (c) => {
				const { publicId } = c.req.valid("query");

				return c.json(await (await operationsFor(c)).getOwn(publicId), 200);
			})
			// みんなのレシピ（全体公開）の一覧と検索。
			.get(
				"/public",
				describeRoute({
					responses: {
						200: jsonResponse(
							"みんなのレシピ（新しい順）と、続きの取り方",
							publicRecipePageSchema,
						),
						...errorResponses(...sessionErrorStatuses, 429),
					},
				}),
				validate("query", searchPublicQuerySchema),
				async (c) => {
					const { query, cursor, tags } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c)).searchPublic({
							query,
							cursor: cursor ?? null,
							tags: tags ?? [],
						}),
						200,
					);
				},
			)
			// 在庫で作れる自分のレシピ（一覧の絞り込み）。
			.get(
				"/makeable",
				describeRoute({
					responses: {
						200: jsonResponse(
							"在庫で作れる自分のレシピ",
							v.array(makeableRecipeSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({})),
				async (c) => {
					const { expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).listMakeable(),
						200,
					);
				},
			)
			// うちの人数（「人分」のレシピを、この人数の量で見る・買い物メモに入れる）。
			.get(
				"/household-size",
				describeRoute({ responses: householdSizeResponses }),
				validate("query", withExpectedUserId({})),
				async (c) => {
					const { expectedUserId } = c.req.valid("query");

					return c.json(
						{
							householdSize: await (
								await operationsFor(c, expectedUserId)
							).getHouseholdSize(),
						},
						200,
					);
				},
			)
			.post(
				"/household-size",
				describeRoute({ responses: householdSizeResponses }),
				validate("json", householdSizeInputSchema),
				async (c) =>
					c.json(
						{
							householdSize: await (await operationsFor(c)).updateHouseholdSize(
								c.req.valid("json").householdSize,
							),
						},
						200,
					),
			)
			// レシピの画面に出す分（中身・作者・日付・もとにしたレシピ）。
			.get(
				"/view",
				describeRoute({
					responses: {
						200: jsonResponse(
							"レシピ（見つからない・見られないときは null）",
							v.nullable(viewableRecipeSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({ publicId: publicIdSchema })),
				async (c) => {
					const { publicId, expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).view(publicId),
						200,
					);
				},
			)
			.post(
				"/unlock",
				describeRoute({
					responses: {
						200: jsonResponse(
							"開けたか（違う・存在しない・非公開は、どれも wrong）",
							v.object({ result: v.picklist(["unlocked", "wrong", "locked"]) }),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("json", unlockInputSchema),
				async (c) =>
					c.json(
						{
							result: await (await operationsFor(c)).unlock(
								c.req.valid("json"),
							),
						},
						200,
					),
			)
			.get(
				"/passphrase",
				describeRoute({ responses: passphraseResponses }),
				validate("query", publicIdQuerySchema),
				async (c) => {
					const { publicId } = c.req.valid("query");

					return c.json(
						{
							passphrase: await (await operationsFor(c)).getPassphrase(
								publicId,
							),
						},
						200,
					);
				},
			)
			.post(
				"/passphrase/regenerate",
				describeRoute({ responses: passphraseResponses }),

				validate("json", publicIdQuerySchema),
				async (c) => {
					const { publicId } = c.req.valid("json");

					return c.json(
						{
							passphrase: await (await operationsFor(c)).regeneratePassphrase(
								publicId,
							),
						},
						200,
					);
				},
			)
			// 読むだけだが、ID が最大 30 個で URL が長くなるため、POST で受ける。
			.post(
				"/linked",
				describeRoute({
					responses: {
						200: jsonResponse(
							"リンク先のレシピ（見つからない・見られないものは含めない）",
							linkedRecipesSchema,
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("json", linkedInputSchema),
				async (c) => {
					const { publicIds, expectedUserId } = c.req.valid("json");

					return c.json(
						await (await operationsFor(c, expectedUserId)).linked(publicIds),
						200,
					);
				},
			)
			// 「つくった！」で、在庫から引くものを決める（引くのは、在庫の API で、端末から）。
			.post(
				"/cook-plan",
				describeRoute({
					responses: {
						200: jsonResponse("在庫から引くもの", recipeCookPlanSchema),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("json", cookPlanInputSchema),
				async (c) => {
					const { expectedUserId, ...input } = c.req.valid("json");

					return c.json(
						await (await operationsFor(c, expectedUserId)).planCook(input),
						200,
					);
				},
			)
			// 材料を在庫と比べて、買い物メモに入れるものを決める（保存はしない。端末のメモを受け取るため、POST）。
			.post(
				"/shopping-plan",
				describeRoute({
					responses: {
						200: jsonResponse(
							"買い物メモに入れるもの",
							recipeShoppingPlanSchema,
						),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("json", shoppingPlanInputSchema),
				async (c) => {
					const { expectedUserId, ...input } = c.req.valid("json");

					return c.json(
						await (await operationsFor(c, expectedUserId)).planShopping(input),
						200,
					);
				},
			)
			.get(
				"/linkable-users",
				describeRoute({
					responses: {
						200: jsonResponse(
							"リンクできる他の人",
							v.array(linkableUserSchema),
						),
						...errorResponses(...sessionErrorStatuses, 429),
					},
				}),
				validate("query", linkableUsersQuerySchema),
				async (c) => {
					const { query } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c)).searchLinkableUsers(query),
						200,
					);
				},
			)
			.get(
				"/linkable-users/recipes",
				describeRoute({
					responses: {
						200: jsonResponse(
							"その人の、全体公開のレシピ",
							v.array(linkableRecipeSchema),
						),
						...errorResponses(...sessionErrorStatuses, 429),
					},
				}),
				validate("query", userRecipesQuerySchema),
				async (c) => {
					const { handle } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c)).listUserPublicRecipes(handle),
						200,
					);
				},
			)
			.get(
				"/parent-merge",
				validate("query", publicIdQuerySchema),
				async (c) => {
					const { publicId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c)).parentMergeSource(publicId),
						200,
					);
				},
			)
			.post(
				"/parent-merge/dismiss",
				validate("json", dismissParentChangesInputSchema),
				async (c) =>
					c.json(
						await (await operationsFor(c)).dismissParentChanges(
							c.req.valid("json"),
						),
						200,
					),
			)
			.post(
				"/update",
				validate(
					"json",
					updateRecipeInputSchema,
					INVALID_RECIPE_DOCUMENT_MESSAGE,
				),
				async (c) => {
					const { document, ...rest } = c.req.valid("json");
					const recipe = toStorage(document);

					return c.json(
						await (await operationsFor(c)).update({ ...rest, recipe }),
						200,
					);
				},
			)
			// アプリのエディタ。文章の解析は、サーバーで行う（recipe-draft.ts）。
			.get(
				"/draft",
				describeRoute({
					responses: {
						200: jsonResponse(
							"自分のレシピの下書き（なければ null）",
							v.nullable(recipeDraftSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({ publicId: publicIdSchema })),
				async (c) => {
					const { publicId, expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).openDraft(publicId),
						200,
					);
				},
			)
			// 「このレシピをもとに作る」。
			.get(
				"/draft/fork",
				describeRoute({
					responses: {
						200: jsonResponse(
							"もとのレシピの中身を写した下書き（もとにできなければ null）",
							v.nullable(recipeDraftSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({ publicId: publicIdSchema })),
				async (c) => {
					const { publicId, expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).openForkDraft(
							publicId,
						),
						200,
					);
				},
			)
			// もとのレシピの変更を取り込む（recipe-parent-changes.ts）。
			.get(
				"/parent-changes",
				describeRoute({
					responses: {
						200: jsonResponse(
							"もとのレシピの変更（なければ null）",
							v.nullable(parentChangesSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("query", withExpectedUserId({ publicId: publicIdSchema })),
				async (c) => {
					const { publicId, expectedUserId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).getParentChanges(
							publicId,
						),
						200,
					);
				},
			)
			.post(
				"/parent-changes/apply",
				describeRoute({
					responses: {
						200: jsonResponse(
							"取り込んだ結果の下書き（比べたあとで変わっていたら null）",
							v.nullable(recipeDraftSchema),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("json", applyParentChangesInputSchema),
				async (c) => {
					const { expectedUserId, ...input } = c.req.valid("json");

					return c.json(
						await (await operationsFor(c, expectedUserId)).applyParentChanges(
							input,
						),
						200,
					);
				},
			)
			.post(
				"/parent-changes/dismiss",
				describeRoute({
					responses: {
						200: jsonResponse(
							"取り込まないことにしたか（比べたあとで変わっていたら false）",
							v.object({ dismissed: v.boolean() }),
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate("json", dismissComparedChangesInputSchema),
				async (c) => {
					const { expectedUserId, ...input } = c.req.valid("json");
					const operations = await operationsFor(c, expectedUserId);

					return c.json(
						{ dismissed: await operations.dismissComparedChanges(input) },
						200,
					);
				},
			)
			.post(
				"/draft/check",
				describeRoute({
					responses: {
						200: jsonResponse("保存前の確認", checkedRecipeDraftSchema),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate(
					"json",
					checkRecipeDraftInputSchema,
					INVALID_RECIPE_DOCUMENT_MESSAGE,
				),
				async (c) => {
					const { draft, edit, expectedUserId } = c.req.valid("json");

					await operationsFor(c, expectedUserId);

					return c.json(checkRecipeDraft(draft, edit), 200);
				},
			)
			.post(
				"/draft/save",
				describeRoute({
					responses: {
						200: jsonResponse(
							"保存したか（保存していなければ、その理由：changed-elsewhere は、ほかの画面で先に保存されていた。parent-changed は、取り込んだもとのレシピが、また変わっていた）",
							v.object({
								result: v.picklist([
									"saved",
									"changed-elsewhere",
									"parent-changed",
								]),
							}),
						),
						...errorResponses(...sessionErrorStatuses, 404, 409),
					},
				}),
				validate(
					"json",
					saveRecipeDraftInputSchema,
					INVALID_RECIPE_DOCUMENT_MESSAGE,
				),
				async (c) => {
					const { draft, overwrite, expectedUserId } = c.req.valid("json");
					const operations = await operationsFor(c, expectedUserId);
					const { document, parent } = readRecipeDraft(draft);
					const recipe = toStorage(document);
					const { publicId, revision } = draft;

					// 新規登録の送り直し（前の保存は済んだが、応答が届かなかった）は、できているレシピに書く。
					if (revision === null && !(await operations.getOwn(publicId))) {
						if (parent.parentPublicId === null) {
							await operations.create(recipe, publicId);
						} else {
							await operations.fork({
								parentPublicId: parent.parentPublicId,
								recipe,
								publicId,
							});
						}

						return c.json({ result: "saved" as const }, 200);
					}

					try {
						await operations.update({
							publicId,
							recipe,
							expectedRevision: overwrite ? null : revision,
							...(parent.parentSnapshot
								? { parentSnapshot: parent.parentSnapshot }
								: {}),
						});
					} catch (error) {
						if (isRecipeChangedElsewhereError(error)) {
							return c.json({ result: "changed-elsewhere" as const }, 200);
						}

						if (isParentChangedAgainError(error)) {
							return c.json({ result: "parent-changed" as const }, 200);
						}

						throw error;
					}

					return c.json({ result: "saved" as const }, 200);
				},
			)
			.post(
				"/delete",
				describeRoute({
					responses: {
						200: jsonResponse("消した", v.object({ deleted: v.literal(true) })),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("json", publicIdQuerySchema),
				async (c) => {
					const { publicId } = c.req.valid("json");

					return c.json(await (await operationsFor(c)).delete(publicId), 200);
				},
			)
			.post(
				"/fork",
				validate(
					"json",
					forkRecipeInputSchema,
					INVALID_RECIPE_DOCUMENT_MESSAGE,
				),
				async (c) => {
					const { parentPublicId, document } = c.req.valid("json");
					const recipe = toStorage(document);

					return c.json(
						await (await operationsFor(c)).fork({ parentPublicId, recipe }),
						200,
					);
				},
			)
			// つくった記録（同じ印での再送は、1回だけ）。返すのは、そのレシピの回数と最後の日。
			.post(
				"/cooks",
				describeRoute({
					responses: {
						200: jsonResponse(
							"つくった回数と最後の日（見られないレシピなら null）",
							v.nullable(recipeCookStatsSchema),
						),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("json", recordCookInputSchema),
				async (c) =>
					c.json(
						await (await operationsFor(c)).recordCook(c.req.valid("json")),
						200,
					),
			)
			// 「元に戻す」で、記録を消す。
			.post(
				"/cooks/cancel",
				describeRoute({
					responses: {
						200: jsonResponse(
							"つくった回数と最後の日（見られないレシピなら null）",
							v.nullable(recipeCookStatsSchema),
						),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("json", cookInputSchema),
				async (c) =>
					c.json(
						await (await operationsFor(c)).cancelCook(c.req.valid("json")),
						200,
					),
			)
			// レシピの画面に出す、自分がつくった回数と最後の日。
			.get(
				"/cooks/stats",
				describeRoute({
					responses: {
						200: jsonResponse(
							"つくった回数と最後の日（見られないレシピなら null）",
							v.nullable(recipeCookStatsSchema),
						),
						...errorResponses(...sessionErrorStatuses, 404),
					},
				}),
				validate("query", publicIdQuerySchema),
				async (c) => {
					const { publicId } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c)).cookStats(publicId),
						200,
					);
				},
			)
			// つくったレシピの一覧（新しい順）。
			.get(
				"/cooks",
				describeRoute({
					responses: {
						200: jsonResponse(
							"つくった記録（新しい順）と、続きの取り方",
							recipeCookPageSchema,
						),
						...errorResponses(...sessionErrorStatuses),
					},
				}),
				validate(
					"query",
					withExpectedUserId({
						cursor: v.optional(v.pipe(v.string(), v.maxLength(100))),
					}),
				),
				async (c) => {
					const { expectedUserId, cursor } = c.req.valid("query");

					return c.json(
						await (await operationsFor(c, expectedUserId)).listCooks(
							cursor ?? null,
						),
						200,
					);
				},
			)
	);
}
