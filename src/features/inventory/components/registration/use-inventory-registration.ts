import { type SubmitEvent, useEffect, useMemo, useState } from "react";
import * as v from "valibot";
import { useButtonAction } from "#/components/button/use-button-action";
import { describeError } from "#/errors/user-facing-error";
import { getDefaultStockUnitLabel } from "#/features/ingredients/domain/default-stock-unit-label";
import {
	findIngredientCatalogEntry,
	type IngredientPurchasePreset,
} from "#/features/ingredients/domain/ingredient-catalog";
import {
	allowsCustomStockUnit,
	customStockUnitValue,
	listRegistrationUnitOptions,
	resolveStockUnitChoice,
	type StockUnitOption,
	toStockUnitValue,
} from "#/features/ingredients/domain/list-stock-unit-options";
import { inferItemCategory } from "#/features/item-category/domain/infer-item-category";
import {
	type ItemCategoryId,
	isItemCategoryId,
} from "#/features/item-category/domain/item-category";
import { formatAmountForUnit } from "#/features/quantity/domain/format-quantity";
import {
	findMeasureUnit,
	largerMeasureUnit,
	toBaseMeasureAmount,
	toBaseMeasureUnit,
} from "#/features/quantity/domain/measure-units";
import { parseQuantityInput } from "#/features/quantity/domain/parse-quantity-input";
import {
	preferMeasureUnit,
	rememberMeasureUnit,
} from "#/features/quantity/infrastructure/measure-unit-preference-storage";
import inventoryData from "../../../../../shared-data/inventory.json";
import quantityData from "../../../../../shared-data/quantity.json";
import {
	parseRegisterInventoryItemInput,
	type RegisterInventoryItemInput,
} from "../../application/register-inventory-item";
import type { InventoryTrackingMode } from "../../domain/apply-inventory-adjustment";
import {
	buildExpiryPrefill,
	type IngredientExpiryDefaults,
	toLotInput,
} from "../../domain/build-expiry-prefill";
import type { ExpiryEstimateLevel } from "../../domain/estimate-lot-expiry";
import {
	type InventoryLotPurchaseUnit,
	toDateString,
} from "../../domain/inventory-lot";
import { inventoryTrackingModeSchema } from "../../domain/inventory-tracking-mode";
import {
	collectPurchaseUnitCandidates,
	emptyPurchaseUnitDraft,
	fitsStockUnit,
	type PurchaseUnitDraft,
	parsePurchaseUnitDraft,
} from "../../domain/purchase-unit-draft";
import { listRegistrationPresets } from "../../domain/registration-presets";
import type { PurchaseUnitMemory } from "../../hooks/use-purchase-unit-memory";
import {
	getLearnedRemainingDays,
	recordExpiryHint,
} from "../../infrastructure/expiry-hints-storage";
import { type ExpiryFieldsValue, emptyExpiryFields } from "../expiry-fields";

// 「g:kg」「ml:L」の選択を、在庫の単位の選択（g:g）と、量を打つ単位（kg）に分ける。ほかの選択は、そのまま。
function splitLargerChoice(choice: string): {
	baseChoice: string;
	inputUnit: string | null;
} {
	const [code, label] = choice.split(":");
	const measure = findMeasureUnit(label);

	return code && label && measure?.isLarger
		? { baseChoice: `${code}:${toBaseMeasureUnit(label)}`, inputUnit: label }
		: { baseChoice: choice, inputUnit: null };
}

// カタログにない食材の、在庫の単位と管理方法の初期値（開いたとき・カタログにない名前にしたとき）。
const initialStockUnit: StockUnitOption = {
	stockUnitCode: "g",
	stockUnitLabel: "g",
};
const initialTrackingMode: InventoryTrackingMode = "estimated";

export type RegisteredInfo = {
	// 登録した食材（サーバーが答えたときだけ）。追加した食材のタイルに、輪を出すために使う。
	inventoryItemId: string | null;
};

type UseInventoryRegistrationOptions = {
	registerInventoryItem: (
		input: RegisterInventoryItemInput,
	) => Promise<unknown>;
	onRegistered: (info: RegisteredInfo) => void;
	// 期限の目安の自動入力のレベル（省略は「確実なものだけ」）。
	expiryEstimateLevel?: ExpiryEstimateLevel;
	// ユーザーが決めた、食材の期限の種類・保存方法（初期値として使う）。
	lookupIngredientDefaults?: (
		ingredientName: string,
	) => IngredientExpiryDefaults | null;
	// 買い物メモの換算の記憶（候補と、決めた換算を覚える先）。
	purchaseUnitMemory?: PurchaseUnitMemory;
	// 在庫にすでにある同じ食材（なければ null）。その単位に固定し、ロットの換算（新しい順）を候補にする。
	findExistingItem?: (ingredientName: string) => ExistingInventoryItem | null;
};

// 在庫にすでにある食材の、登録に使うところ。
export type ExistingInventoryItem = StockUnitOption & {
	// 保存したカテゴリ、なければ名前から推定したもの。
	categoryId: ItemCategoryId | null;
	// ロットの換算（新しい順）。
	purchaseUnits: readonly InventoryLotPurchaseUnit[];
};

function readInventoryItemId(result: unknown): string | null {
	if (typeof result !== "object" || result === null) {
		return null;
	}

	const inventoryItem = (result as { inventoryItem?: unknown }).inventoryItem;

	if (typeof inventoryItem !== "object" || inventoryItem === null) {
		return null;
	}

	const id = (inventoryItem as { inventoryItemId?: unknown }).inventoryItemId;

	return typeof id === "string" ? id : null;
}

// 在庫への直接登録の状態と操作。登録のパネルを閉じても入力が残るよう、パネルの外（開く側）で持つ。
// 買い物メモを経由せず、塩・醤油のように、買った記録のない食材も登録できる。
export function useInventoryRegistration({
	registerInventoryItem,
	onRegistered,
	expiryEstimateLevel = "reliable",
	lookupIngredientDefaults,
	purchaseUnitMemory,
	findExistingItem,
}: UseInventoryRegistrationOptions) {
	const [ingredientName, setIngredientName] = useState("");
	// 在庫の単位の選択（"g:g" の形。マスタにない食材は、"custom"＝自分で入力した呼び名の個数）。
	const [unitChoice, setUnitChoice] = useState(
		toStockUnitValue(initialStockUnit),
	);
	const [customUnitLabel, setCustomUnitLabel] = useState("");
	const [trackingMode, setTrackingMode] =
		useState<InventoryTrackingMode>(initialTrackingMode);
	// ユーザーが単位・管理方法を選んだら、カタログにない名前に変えても、初期値に戻さない。
	// （選んでいなければ、名前を変えるたびに、その名前に合わせて入れ直す。「塩」→「塩こうじ」で、塩の「数えない」を残さない。）
	const [isUnitTouched, setIsUnitTouched] = useState(false);
	const [isTrackingModeTouched, setIsTrackingModeTouched] = useState(false);
	const [initialQuantity, setInitialQuantity] = useState("");
	// 選んだカテゴリ（"" は「未設定」を選んだ）。null は選んでいない（名前から推定する）。
	const [chosenCategoryId, setChosenCategoryId] = useState<
		ItemCategoryId | "" | null
	>(null);
	// ロットの換算（「1個＝110g」「1パック＝300g」。量が空なら、なし）。個数の食材では、呼び名は在庫の単位。
	const [purchaseUnitDraft, setPurchaseUnitDraft] = useState<PurchaseUnitDraft>(
		() => emptyPurchaseUnitDraft("個"),
	);
	const [expiry, setExpiry] = useState<ExpiryFieldsValue>(emptyExpiryFields);
	// ユーザーが期限の欄を触ったら、食材名を変えても、目安で上書きしない。
	const [isExpiryTouched, setIsExpiryTouched] = useState(false);
	const [presets, setPresets] = useState<readonly IngredientPurchasePreset[]>(
		[],
	);
	// クイック入力の基準になる、今日（日本時間）。
	const today = useMemo(() => toDateString(new Date()), []);
	const submitAction = useButtonAction();
	const isSubmitting = submitAction.isPending;
	const [errorMessage, setErrorMessage] = useState<string | null>(null);
	// 開いている間に追加したもの（「卵 6個」「塩」。連続して登録していることの手応え）。
	const [added, setAdded] = useState<readonly string[]>([]);

	function changeName(value: string) {
		setIngredientName(value);

		// カタログにある食材なら、在庫の単位と管理方法の初期値を入れる（あとから変更できる）。
		const entry = findIngredientCatalogEntry(value);

		const nextOptions = listRegistrationUnitOptions(value);

		if (entry) {
			setUnitChoice(
				toStockUnitValue({
					stockUnitCode: entry.stockUnitCode,
					// g・ml の食材は、最後に選んだ方（kg・L）で打てるようにする。
					stockUnitLabel: preferMeasureUnit(
						value,
						getDefaultStockUnitLabel(entry.stockUnitCode),
					),
				}),
			);
			setTrackingMode(entry.defaultTrackingMode);
		} else {
			// カタログにない名前：選んでいない欄は、初期値に戻す（途中で通ったカタログの食材の値を残さない）。
			if (!isTrackingModeTouched) {
				setTrackingMode(initialTrackingMode);
			}

			if (!isUnitTouched) {
				setUnitChoice(
					toStockUnitValue({
						...initialStockUnit,
						stockUnitLabel: preferMeasureUnit(
							value,
							initialStockUnit.stockUnitLabel,
						),
					}),
				);
			} else if (
				unitChoice !== customStockUnitValue &&
				!nextOptions.some(
					(option) =>
						toStockUnitValue(option) ===
						splitLargerChoice(unitChoice).baseChoice,
				)
			) {
				setUnitChoice(toStockUnitValue(nextOptions[0] ?? initialStockUnit));
			}
		}

		// 換算の量の単位も、まだ打っていなければ、最後に選んだ方（g か kg）にする。
		setPurchaseUnitDraft((draft) =>
			draft.quantityText.trim() === ""
				? {
						...draft,
						quantityUnitLabel: preferMeasureUnit(
							value,
							toBaseMeasureUnit(draft.quantityUnitLabel),
						),
					}
				: draft,
		);

		// カタログにある食材の、買うときの数量（数量ボタン）。
		setPresets(entry?.presets ?? []);
	}

	// 単位の選択を変える。g・kg などは、次の既定にする（この端末だけ）。
	function chooseUnit(value: string) {
		setUnitChoice(value);
		setIsUnitTouched(true);
		const [, label] = value.split(":");

		if (label) {
			rememberMeasureUnit(ingredientName, label);
		}
	}

	function chooseCategory(value: string) {
		setChosenCategoryId(isItemCategoryId(value) ? value : "");
	}

	function changeTrackingMode(value: string) {
		setTrackingMode(v.parse(inventoryTrackingModeSchema, value));
		setIsTrackingModeTouched(true);
	}

	function changeExpiry(value: ExpiryFieldsValue) {
		setExpiry(value);
		setIsExpiryTouched(true);
	}

	// マスタにある単位だけを、選べる。マスタにない食材は、自分で呼び名を入力することもできる（空なら「個」）。
	// 在庫にすでにある食材は、その単位に固定する（違う単位で打った数を、その単位の数として足さないように）。
	// 単位を変えるのは、在庫の「単位を変える」から。
	const existingItem =
		ingredientName.trim() === ""
			? null
			: (findExistingItem?.(ingredientName) ?? null);
	const existingUnit: StockUnitOption | null = existingItem
		? {
				stockUnitCode: existingItem.stockUnitCode,
				stockUnitLabel: existingItem.stockUnitLabel,
			}
		: null;
	const allowsCustomUnit =
		!existingUnit && allowsCustomStockUnit(ingredientName);
	// 在庫にある食材のカテゴリは、在庫の食材のパネルで変える（登録では変えない）。
	const categoryId: ItemCategoryId | null = existingItem
		? existingItem.categoryId
		: chosenCategoryId === null
			? inferItemCategory(ingredientName)
			: chosenCategoryId || null;

	// 食材名・カテゴリ・目安の設定が変わったとき、期限の欄（触っていなければ）に、目安を入れ直す。
	// biome-ignore lint/correctness/useExhaustiveDependencies: 食材名・カテゴリと設定が変わったときだけ、入れ直す。
	useEffect(() => {
		if (isExpiryTouched) {
			return;
		}

		setExpiry(
			ingredientName.trim() === ""
				? emptyExpiryFields
				: buildExpiryPrefill({
						ingredientName,
						acquiredOn: today,
						level: expiryEstimateLevel,
						learnedRemainingDays: getLearnedRemainingDays(ingredientName),
						userDefaults: lookupIngredientDefaults?.(ingredientName) ?? null,
						categoryId,
					}),
		);
	}, [
		ingredientName,
		categoryId,
		expiryEstimateLevel,
		lookupIngredientDefaults,
		today,
	]);
	const unitOptions = existingUnit
		? [existingUnit]
		: listRegistrationUnitOptions(ingredientName);
	// 「g:kg」のような選択は、在庫の単位は g のまま、量を kg で打つ。
	const { baseChoice, inputUnit } = splitLargerChoice(unitChoice);
	const stockUnit: StockUnitOption =
		existingUnit ??
		resolveStockUnitChoice(
			ingredientName,
			baseChoice,
			customUnitLabel.trim() || "個",
		) ??
		unitOptions[0] ??
		initialStockUnit;
	// 量の欄の単位（kg で打つなら kg）。
	const inputUnitLabel =
		inputUnit && baseChoice === toStockUnitValue(stockUnit)
			? inputUnit
			: stockUnit.stockUnitLabel;
	// 選択の欄の候補。g・ml のすぐ後ろに、kg・L を並べる。
	const unitSelectOptions = unitOptions.flatMap((option) => {
		const larger = largerMeasureUnit(option.stockUnitLabel);
		const base = {
			value: toStockUnitValue(option),
			label: option.stockUnitLabel,
		};

		return larger
			? [base, { value: `${option.stockUnitCode}:${larger}`, label: larger }]
			: [base];
	});
	const unitSelectValue =
		unitChoice === customStockUnitValue && !existingUnit
			? customStockUnitValue
			: inputUnitLabel === stockUnit.stockUnitLabel
				? toStockUnitValue(stockUnit)
				: `${stockUnit.stockUnitCode}:${inputUnitLabel}`;

	// 換算は、ロットの編集と同じく、どの在庫の単位でも決められる（有無だけの食材は、パネルが出さない）。
	// 個数の食材は「1個＝110g」の形で、呼び名は在庫の単位に固定。ほかは「1パック＝300g」のように呼び名も入れる。
	const isCountStock = stockUnit.stockUnitCode === "count";
	const effectivePurchaseUnitDraft: PurchaseUnitDraft = isCountStock
		? { ...purchaseUnitDraft, label: stockUnit.stockUnitLabel }
		: purchaseUnitDraft;
	const purchaseUnitCandidates = collectPurchaseUnitCandidates([
		...(existingItem?.purchaseUnits ?? []),
		...(purchaseUnitMemory?.candidates(ingredientName) ?? []),
	]).filter(
		(unit) =>
			(!isCountStock || unit.label === stockUnit.stockUnitLabel) &&
			fitsStockUnit(unit, stockUnit.stockUnitLabel),
	);
	// 1つあたりの量の単位。個数の食材に「1個＝1個」はないので、g・ml（ほかの呼び名は「その他」で、1袋＝6枚）。
	const purchaseUnitQuantityUnits = isCountStock
		? ["g", "ml"]
		: ["g", "ml", stockUnit.stockUnitLabel];

	// markAsAvailable が true のときは、数量を入れず、「ある」（有無だけ）で登録する（塩・醤油など）。
	async function submit(markAsAvailable: boolean) {
		if (isSubmitting) {
			return false;
		}

		setErrorMessage(null);

		if (ingredientName.trim() === "") {
			setErrorMessage(inventoryData.registration.errorMessages.nameRequired);

			return false;
		}

		// 数量が、数として読めないとき（負の数、文字など）は、送らない。
		if (
			!markAsAvailable &&
			initialQuantity.trim() !== "" &&
			parseQuantityInput(initialQuantity) === null
		) {
			setErrorMessage(quantityData.errorMessages.unreadable);

			return false;
		}

		let input: RegisterInventoryItemInput;
		let purchaseUnit: InventoryLotPurchaseUnit | null = null;

		try {
			purchaseUnit = markAsAvailable
				? null
				: parsePurchaseUnitDraft(
						effectivePurchaseUnitDraft,
						stockUnit.stockUnitLabel,
					);
			input = parseRegisterInventoryItemInput({
				transactionId: crypto.randomUUID(),
				ingredientName,
				stockUnitCode: stockUnit.stockUnitCode,
				stockUnitLabel: stockUnit.stockUnitLabel,
				trackingMode,
				categoryId,
				// 空欄は、数量なしで食材だけを登録する。
				// kg・L で打った量は、在庫の単位（g・ml）にする。
				initialQuantity:
					markAsAvailable || initialQuantity.trim() === ""
						? 0
						: toBaseMeasureAmount({
								quantity: parseQuantityInput(initialQuantity) ?? Number.NaN,
								unitLabel: inputUnitLabel,
							}).quantity,
				markAsAvailable,
				lot: {
					...toLotInput(expiry),
					...(purchaseUnit ? { purchaseUnit } : {}),
				},
			});
		} catch (error) {
			setErrorMessage(describeError(error, "入力内容を確認してください"));

			return false;
		}

		try {
			const result = await registerInventoryItem(input);

			setAdded((current) => [
				...current,
				markAsAvailable || input.initialQuantity === 0
					? input.ingredientName
					: `${input.ingredientName} ${formatAmountForUnit(input.initialQuantity, input.stockUnitLabel)}`,
			]);
			// 食材名・数量・期限は空に戻す。管理方法と、期限の自動入力の設定は、そのまま（続けて登録しやすいように）。
			setIngredientName("");
			setInitialQuantity("");
			// 単位は食材ごとなので、次の食材では、選び直していなければ、名前に合わせて入れ直す。
			setIsUnitTouched(false);
			setChosenCategoryId(null);
			setPurchaseUnitDraft(emptyPurchaseUnitDraft("個"));
			// 決めた換算は、買い物メモの候補にもなるよう、覚える。
			if (purchaseUnit) {
				void purchaseUnitMemory?.remember(
					input.ingredientName,
					purchaseUnit,
					input.trackingMode,
				);
			}
			// 入力した期限（目安ではないもの）は、次の目安のために、覚える。
			if (expiry.expirySource === "entered" && expiry.expiresOn !== "") {
				recordExpiryHint({
					ingredientName: input.ingredientName,
					acquiredOn: today,
					expiresOn: expiry.expiresOn,
					storage: expiry.storage === "" ? null : expiry.storage,
				});
			}

			setExpiry(emptyExpiryFields);
			setIsExpiryTouched(false);
			setPresets([]);
			onRegistered({ inventoryItemId: readInventoryItemId(result) });

			return true;
		} catch (error) {
			setErrorMessage(
				describeError(
					error,
					"在庫に追加できませんでした。通信を確認してください",
				),
			);

			return false;
		}
	}

	// 管理方法が「有無だけ」なら、数量はなく、「ある」で登録する。
	function submitCurrent() {
		void submitAction.run(() => submit(trackingMode === "presence"));
	}

	function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
		event.preventDefault();
		submitCurrent();
	}

	// 閉じたら、追加したものの一覧と、失敗の文を消す（入力は残す）。
	function resetSession() {
		setAdded([]);
		setErrorMessage(null);
	}

	const presetQuantities = listRegistrationPresets(
		presets,
		stockUnit,
		inputUnitLabel,
	);

	return {
		ingredientName,
		changeName,
		unitChoice,
		chooseUnit,
		unitSelectOptions,
		unitSelectValue,
		inputUnitLabel,
		customUnitLabel,
		setCustomUnitLabel,
		stockUnit,
		allowsCustomUnit,
		isStockUnitLocked: existingUnit !== null,
		categoryId,
		chooseCategory,
		isCategoryLocked: existingItem !== null,
		trackingMode,
		changeTrackingMode,
		initialQuantity,
		setInitialQuantity,
		isPurchaseUnitLabelEditable: !isCountStock,
		purchaseUnitDraft: effectivePurchaseUnitDraft,
		setPurchaseUnitDraft,
		purchaseUnitCandidates,
		purchaseUnitQuantityUnits,
		presetQuantities,
		expiry,
		changeExpiry,
		today,
		isSubmitting,
		submitAction,
		errorMessage,
		added,
		submit,
		submitCurrent,
		handleSubmit,
		resetSession,
	};
}

export type InventoryRegistration = ReturnType<typeof useInventoryRegistration>;
