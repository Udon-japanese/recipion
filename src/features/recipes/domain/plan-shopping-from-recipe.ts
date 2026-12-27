import {
	convertAmountToStockQuantity,
	toMeasuredStockUnit,
} from "#/features/ingredients/domain/convert-to-stock-quantity";
import { findIngredientCatalogEntry } from "#/features/ingredients/domain/ingredient-catalog";
import {
	type IngredientDictionary,
	isUnmanagedIngredient,
	toCanonicalIngredientName,
} from "#/features/ingredients/domain/ingredient-dictionary";
import {
	type AlternateAmount,
	type AmountRange,
	parseAlternateAmount,
	parseAmountRange,
} from "#/features/ingredients/domain/parse-ingredient-line";
import { findInventoryItemByName } from "#/features/inventory/domain/build-expiry-prefill";
import type { InventoryLot } from "#/features/inventory/domain/inventory-lot";
import type { InventoryTrackingMode } from "#/features/inventory/domain/inventory-tracking-mode";
import type { InventoryUnitCode } from "#/features/inventory/domain/inventory-unit";
import { convertLotUnitAmount } from "#/features/inventory/domain/lot-unit-decrease";
import {
	findShoppingItemMemory,
	type ShoppingItemMemory,
} from "#/features/shopping/domain/shopping-item-memory";
import { findStandInCandidates, type StandInMode } from "./find-stand-ins";
import {
	type IngredientStock,
	type IngredientStockJudgment,
	judgeIngredientStock,
	type RecipeIngredientNeed,
} from "./judge-ingredient-stock";
import type { RecipeEditorIngredientNode } from "./recipe-editor-document";

// レシピの材料1行（グループは含まない）。
export type RecipeShoppingNeed = {
	id: string;
	name: string;
	// 「少々」「適量」「60~70g」など、数量にできない分量は null。
	quantity: number | null;
	unitLabel: string | null;
	amountText: string | null;
	// 分量が範囲（「60~70g」）のとき、その下限と上限（quantity は null のまま）。買い物と「作った」では、上限を使う（withRangeUpperBound）。
	range?: AmountRange;
	// 分量の言い換え（「1枚(250g)」の 250g）。在庫の単位と、そのまま比べられるときに使う（convertAmountToStockQuantity）。
	alternate?: AlternateAmount;
	// 材料が、他のレシピへのリンクのとき、そのレシピ（そのレシピの材料を、展開して使う。この行自体は、買い物の候補にしない）。
	linkedRecipe?: { publicId: string; name: string };
	// リンク先のレシピから展開した材料のとき、そのレシピの名前（一覧で、まとめて表示する）。
	sectionTitle?: string;
	// 同じ食材の行を1行にまとめたとき、元の分量の原文（内訳の表示用）。まとめていなければ、なし。
	mergedAmountTexts?: string[];
	// 量を変えたときの増減のしかた（scale-weight.ts。省略は通常）。
	scaleWeight?: number;
};

// 在庫の1食材（在庫の一覧から、必要な項目だけ）。
export type RecipeShoppingStockItem = {
	name: string;
	quantity: number;
	stockUnitCode: InventoryUnitCode;
	stockUnitLabel: string;
	// 省略は、数量を追う管理。
	trackingMode?: InventoryTrackingMode;
	// 「作った」で入れたできあがり（作り置き）の元のレシピ。ある食材は、名前での突き合わせの対象にしない。
	sourceRecipePublicId?: string;
	// 在庫のあるロット。ロットの換算（1個＝110g など）で量るのに使う。省略は、ロットの換算を使わない。
	lots?: readonly InventoryLot[];
};

// 買い物メモにある項目（未購入だけを渡す）。
export type RecipeShoppingMemoItem = {
	id: string;
	name: string;
	quantity: number;
	unitLabel: string | null;
};

// 買い物メモに、同じ食材がすでにあるときの扱い。
export const duplicateModes = ["max", "sum", "skip"] as const;
export type DuplicateMode = (typeof duplicateModes)[number];

// メモに入れる量：いつもの量（覚えた、前回の数量・単位）／レシピの量（足りない分、またはレシピの量）。
export const shoppingAmountModes = ["usual", "recipe"] as const;
export type ShoppingAmountMode = (typeof shoppingAmountModes)[number];

export type RecipeShoppingStock =
	// 在庫の情報がない（ログインしていない）。必要なものとして扱う。
	| { kind: "unknown" }
	// 「管理しない」材料（水など）。在庫もメモも見ず、入れない。
	| { kind: "unmanaged" }
	| {
			kind: "judged";
			judgment: IngredientStockJudgment;
			// 代わりになる食材（冷凍野菜など）の在庫で足りているとき、その食材の名前。
			standInName?: string;
			// 代わりの食材の在庫で足りるが、使うかどうかを本人が選ぶもの（設定・形の決まった冷凍）。
			// 足りているとは判定しない（初期でチェックする）。知らせるだけ。量を満たさないものは入れない。
			askStandIns?: RecipeShoppingStandIn[];
	  };

// 在庫を見て判定した（または、在庫の情報がない）状態。「管理しない」材料は、判定しない。
type JudgedOrUnknownStock = Exclude<RecipeShoppingStock, { kind: "unmanaged" }>;

// 知らせる代わりの食材と、その在庫の量。
export type RecipeShoppingStandIn = {
	name: string;
	quantity: number;
	stockUnitCode: InventoryUnitCode;
	stockUnitLabel: string;
	isPresenceOnly: boolean;
};

export type RecipeShoppingRow = {
	need: RecipeShoppingNeed;
	stock: RecipeShoppingStock;
	// 買い物メモに入れる量（いつもの量で入れるときは、その量。それ以外は recipeAmount と同じ）。
	amount: { quantity: number; unitLabel: string | null };
	// レシピから決まる量（足りない分。比べられないときは、レシピの量）。
	recipeAmount: { quantity: number; unitLabel: string | null };
	// amount が、いつもの量か。
	isUsualAmount: boolean;
	// いつもの量が、レシピから決まる量（recipeAmount）より少ないとき、その差（recipeAmount の単位）。比べられなければ null。
	usualShortfall: number | null;
	existing: RecipeShoppingMemoItem | null;
	// add: 新しい項目を作る / update: メモの項目の数量を変える / keep: メモのまま（変更なし）。
	plan: "add" | "update" | "keep";
	// keep の理由。
	keepReason:
		| "already-enough"
		| "skip-mode"
		| "incomparable-unit"
		| "unmanaged"
		| null;
	// update / add のあとの数量。
	nextQuantity: number;
	defaultChecked: boolean;
};

// 料理の計量の単位は、買う単位にならない（買い物メモでは、「1」で入れる）。
const measuringUnits = new Set([
	"大さじ",
	"小さじ",
	"カップ",
	"ひとつまみ",
	"つ",
	"cm",
	"合",
]);

export function flattenRecipeIngredients(
	nodes: readonly RecipeEditorIngredientNode[],
): RecipeShoppingNeed[] {
	const needs: RecipeShoppingNeed[] = [];

	for (const node of nodes) {
		if (node.type === "group") {
			needs.push(...flattenRecipeIngredients(node.children));
		} else if (node.name.trim() !== "") {
			const range =
				node.quantity === null && node.amountText !== null
					? parseAmountRange(node.amountText)
					: null;
			const alternate =
				node.amountText !== null ? parseAlternateAmount(node.amountText) : null;

			needs.push({
				id: node.id,
				name: node.name,
				quantity: node.quantity,
				unitLabel: node.unitLabel,
				amountText: node.amountText,
				...(range ? { range } : {}),
				...(alternate ? { alternate } : {}),
				...(node.scaleWeight === undefined
					? {}
					: { scaleWeight: node.scaleWeight }),
			});
		}
	}

	return needs;
}

// 範囲の分量（「60~70g」）を、上限の数量にする。原文の分量は、そのまま残す。
// 買い物も「作った」も上限を使う（在庫が実際より多く見えて、作るときに足りない、を避ける。買う量と引く量もそろう）。
export function withRangeUpperBound(
	need: RecipeShoppingNeed,
): RecipeShoppingNeed {
	return need.quantity === null && need.range
		? { ...need, quantity: need.range.max }
		: need;
}

// レシピの量を、買い物メモの量にする（計量の単位や、数量にできない量は、「1」にする）。
function toMemoAmount(need: RecipeShoppingNeed): {
	quantity: number;
	unitLabel: string | null;
} {
	const isMeasuring =
		need.unitLabel !== null && measuringUnits.has(need.unitLabel);

	if (need.quantity === null || isMeasuring) {
		return { quantity: 1, unitLabel: null };
	}

	return { quantity: need.quantity, unitLabel: need.unitLabel };
}

function roundQuantity(value: number): number {
	return Number(value.toFixed(6));
}

// 買い物メモの項目と、追加する量から、メモの更新を決める（単位が違えば、変えない）。
function resolveDuplicate(
	existing: RecipeShoppingMemoItem,
	amount: { quantity: number; unitLabel: string | null },
	mode: DuplicateMode,
): Pick<RecipeShoppingRow, "plan" | "keepReason" | "nextQuantity"> {
	if (mode === "skip") {
		return {
			plan: "keep",
			keepReason: "skip-mode",
			nextQuantity: existing.quantity,
		};
	}

	if ((existing.unitLabel ?? null) !== (amount.unitLabel ?? null)) {
		return {
			plan: "keep",
			keepReason: "incomparable-unit",
			nextQuantity: existing.quantity,
		};
	}

	const nextQuantity =
		mode === "sum"
			? roundQuantity(existing.quantity + amount.quantity)
			: Math.max(existing.quantity, amount.quantity);

	return nextQuantity === existing.quantity
		? { plan: "keep", keepReason: "already-enough", nextQuantity }
		: { plan: "update", keepReason: null, nextQuantity };
}

export type PlanShoppingFromRecipeInput = {
	needs: readonly RecipeShoppingNeed[];
	// 在庫の一覧。null は、在庫の情報がない（ゲスト）。
	stockItems: readonly RecipeShoppingStockItem[] | null;
	memoItems: readonly RecipeShoppingMemoItem[];
	duplicateMode: DuplicateMode;
	// 冷凍野菜を、生の野菜の代わりに使うか（省略は auto）。
	standInMode?: StandInMode;
	// ユーザーの食材辞書（自分で足した呼び名でも、在庫・メモの同じ食材に当てる）。ゲストは省略。
	dictionary?: IngredientDictionary;
	// 入れる量（省略は recipe）。usual は、いつもの買い方を覚えている食材だけ、その量にする。
	amountMode?: ShoppingAmountMode;
	itemMemories?: Readonly<
		Record<string, Pick<ShoppingItemMemory, "quantity" | "unitLabel">>
	>;
	// 別の形で買うことになっている材料（条件つきのメモの「そうなら」に入れるときの、条件の材料）。同じ食材の行は、初期でチェックしない。
	plannedItems?: readonly { name: string }[];
};

function toIngredientStock(item: RecipeShoppingStockItem): IngredientStock {
	return {
		quantity: item.quantity,
		stockUnitCode: item.stockUnitCode,
		stockUnitLabel: item.stockUnitLabel,
		isPresenceOnly: item.trackingMode === "presence",
		lots: item.lots,
	};
}

/**
 * いつもの量を、レシピから決まる量の単位で表す（比べられなければ null）。
 * 単位が同じなら、そのまま。レシピから決まる量が在庫の単位なら、ロットの換算で直す。
 * ロットの換算がなければ、重さ・体積（g・ml など）だけ、カタログの換算で直す
 * （袋・パックなどは、中身の数が分からないため、比べない）。
 */
function toRecipeAmountUnit(
	usual: { quantity: number; unitLabel: string | null },
	recipeAmount: { quantity: number; unitLabel: string | null },
	stockItem: RecipeShoppingStockItem | undefined,
	name: string,
): number | null {
	if ((usual.unitLabel ?? null) === (recipeAmount.unitLabel ?? null)) {
		return usual.quantity;
	}

	if (!stockItem || recipeAmount.unitLabel !== stockItem.stockUnitLabel) {
		return null;
	}

	if (!usual.unitLabel) {
		return null;
	}

	return (
		convertLotUnitAmount(
			stockItem.lots ?? [],
			{ quantity: usual.quantity, unitLabel: usual.unitLabel },
			stockItem,
		) ??
		(toMeasuredStockUnit(usual.unitLabel)
			? convertAmountToStockQuantity(
					usual,
					stockItem,
					findIngredientCatalogEntry(name),
				)
			: null)
	);
}

// その食材の在庫で足りていなければ、代わりになる食材（冷凍野菜など）の在庫で、必要な量を満たすかも見る。
function judgeWithStandIns(
	need: RecipeIngredientNeed,
	stockItem: RecipeShoppingStockItem | undefined,
	stockItems: readonly RecipeShoppingStockItem[],
	mode: StandInMode,
): JudgedOrUnknownStock {
	const judgment = judgeIngredientStock(
		need,
		stockItem ? toIngredientStock(stockItem) : null,
	);

	if (judgment.status === "enough") {
		return { kind: "judged", judgment };
	}

	const candidates = findStandInCandidates(need, stockItems, mode);
	const [auto] = candidates.auto;

	if (auto) {
		return {
			kind: "judged",
			judgment: {
				status: "enough",
				basis: auto.required === null ? "presence" : "compared",
			},
			standInName: auto.item.name,
		};
	}

	return {
		kind: "judged",
		judgment,
		...(candidates.ask.length > 0
			? {
					askStandIns: candidates.ask.map(({ item }) => ({
						name: item.name,
						quantity: item.quantity,
						stockUnitCode: item.stockUnitCode,
						stockUnitLabel: item.stockUnitLabel,
						isPresenceOnly: item.trackingMode === "presence",
					})),
				}
			: {}),
	};
}

/**
 * レシピの材料から、買い物メモへ入れる項目を決める。
 * - 在庫で足りているか判定する（数量を比べ、比べられなければ、在庫の有無。judgeIngredientStock）。
 * - 足りなければ、代わりの食材（冷凍野菜など）の在庫で、必要な量を満たすかも見る（設定に従う。findStandInCandidates）。
 * - 買い物メモに、同じ食材があれば、扱い（多い方に合わせる／合算／追加しない）に従う（同じ単位の行を優先する）。
 * - 量は、渡された needs のまま（人数を変えたときの割合は、呼び出し側で掛けてある。scaleRecipeNeed）。
 */
export function planShoppingFromRecipe(
	input: PlanShoppingFromRecipeInput,
): RecipeShoppingRow[] {
	return input.needs.map((need): RecipeShoppingRow => {
		// 「管理しない」材料は、候補にしない（行は残し、理由を見せる）。
		if (isUnmanagedIngredient(need.name, input.dictionary)) {
			const amount = toMemoAmount(need);

			return {
				need,
				stock: { kind: "unmanaged" },
				amount,
				recipeAmount: amount,
				isUsualAmount: false,
				usualShortfall: null,
				existing: null,
				plan: "keep",
				keepReason: "unmanaged",
				nextQuantity: amount.quantity,
				defaultChecked: false,
			};
		}

		// 照合・換算・代わりの食材は、辞書の代表の名前で見る（行に出す名前は、元のまま）。
		const matchName = toCanonicalIngredientName(need.name, input.dictionary);
		const stockItem = input.stockItems
			? findInventoryItemByName(input.stockItems, matchName, input.dictionary)
			: undefined;

		const needForJudgment = {
			name: matchName,
			quantity: need.quantity,
			unitLabel: need.unitLabel,
			alternate: need.alternate,
		};

		const stock: JudgedOrUnknownStock =
			input.stockItems === null
				? { kind: "unknown" }
				: judgeWithStandIns(
						needForJudgment,
						stockItem,
						input.stockItems,
						input.standInMode ?? "auto",
					);

		const isNeeded =
			stock.kind === "unknown" || stock.judgment.status === "short";

		// 足りない分が分かるときは、その量（在庫の単位）。それ以外は、レシピの量。
		const recipeAmount =
			stock.kind === "judged" &&
			stock.judgment.status === "short" &&
			stock.judgment.shortage !== null &&
			stockItem
				? {
						quantity: stock.judgment.shortage,
						unitLabel: stockItem.stockUnitLabel,
					}
				: toMemoAmount(need);
		// いつもの量で入れるときは、覚えた前回の数量・単位（覚えていなければ、レシピの量）。
		const memory =
			input.amountMode === "usual" && input.itemMemories
				? (findShoppingItemMemory(input.itemMemories, need.name) ??
					findShoppingItemMemory(input.itemMemories, matchName))
				: undefined;
		const amount = memory
			? { quantity: memory.quantity, unitLabel: memory.unitLabel }
			: recipeAmount;
		const usualInRecipeUnit =
			memory && isNeeded
				? toRecipeAmountUnit(amount, recipeAmount, stockItem, matchName)
				: null;
		const amounts = {
			amount,
			recipeAmount,
			isUsualAmount: memory !== undefined,
			usualShortfall:
				usualInRecipeUnit !== null && usualInRecipeUnit < recipeAmount.quantity
					? roundQuantity(recipeAmount.quantity - usualInRecipeUnit)
					: null,
		};

		// 同じ食材の行が複数あれば、追加する量と同じ単位の行を相手にする（なければ、最初の行）。
		// 比べるのは、その1行だけ（ほかの行は変えず、行をまとめることもしない）。
		const sameIngredient = input.memoItems.filter(
			(memoItem) =>
				findInventoryItemByName([memoItem], matchName, input.dictionary) !==
				undefined,
		);
		const existing =
			sameIngredient.find(
				(memoItem) =>
					(memoItem.unitLabel ?? null) === (amount.unitLabel ?? null),
			) ??
			sameIngredient[0] ??
			null;

		if (!existing) {
			const isPlanned = (input.plannedItems ?? []).some(
				(planned) =>
					findInventoryItemByName([planned], matchName, input.dictionary) !==
					undefined,
			);

			return {
				need,
				stock,
				...amounts,
				existing: null,
				plan: "add" as const,
				keepReason: null,
				nextQuantity: amount.quantity,
				defaultChecked: isNeeded && !isPlanned,
			};
		}

		const resolved = resolveDuplicate(existing, amount, input.duplicateMode);

		return {
			need,
			stock,
			...amounts,
			existing,
			...resolved,
			// すでにメモにあるものは、変更があるときだけ、初期でチェックする。
			defaultChecked: isNeeded && resolved.plan === "update",
		};
	});
}
