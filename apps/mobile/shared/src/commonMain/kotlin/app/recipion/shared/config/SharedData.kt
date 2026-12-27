package app.recipion.shared.config

import app.recipion.shared.api.gen.RecipeShoppingChoice
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import app.recipion.shared.inventory.ExpiryKind
import app.recipion.shared.inventory.ExpiryLevel
import app.recipion.shared.inventory.InventoryGroupBy
import app.recipion.shared.inventory.InventoryStorage
import app.recipion.shared.inventory.InventoryZone
import app.recipion.shared.recipe.ParentMergeData
import app.recipion.shared.recipe.RecipeVisibility
import app.recipion.shared.recipe.RecipeCompletionRules
import app.recipion.shared.recipe.RecipeEditorData
import app.recipion.shared.recipe.RecipeOwnerMessages
import app.recipion.shared.report.ReportForm
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class AuthData(
    val otpLength: Int,
    val otpExpiresInSeconds: Int,
    val otpResendCooldownSeconds: Int,
    val rateLimitedCode: String,
    val errorMessagesByCode: Map<String, String>,
    val fallbackErrorMessage: String,
)

internal val authData: AuthData = Json.decodeFromString(AUTH_JSON)

@Serializable
internal data class QuantityData(
    val measures: Measures,
    val largerMeasureFactor: Int,
    // 料理の計量の単位が、何 ml か。
    val cookingVolumes: Map<String, Double>,
    val genericCountUnit: String,
    val countLikeUnits: Set<String>,
    val inputUnitCodes: Map<String, String>,
    // 単位のコードのうち、呼び名ではないものの、読み方。
    val inputUnitCodeLabels: Map<String, String>,
    val vulgarFractions: Map<String, String>,
    val fractionDenominators: List<Int>,
    val defaultStockUnitLabels: Map<StockUnitCode, String>,
    // 単位（小文字）ごとの、量の欄のボタン。
    val quantityButtons: Map<String, QuantityButtons>,
    val shares: List<Share>,
    val errorMessages: ErrorMessages,
) {
    // set は欄をその値にし、add は欄の値に足す（どちらか片方だけを持つ）。
    @Serializable
    data class QuantityButtons(val set: List<String> = emptyList(), val add: List<Double> = emptyList())

    // 今ある量の、何分の1か。
    @Serializable
    data class Share(val label: String, val divisor: Int)

    @Serializable
    data class Measures(val weight: Measure, val volume: Measure)

    // larger は、base の largerMeasureFactor 倍の単位。aliases は、その単位として読む書き方（小文字）。
    @Serializable
    data class Measure(val base: String, val larger: String, val baseAliases: List<String>, val largerAliases: List<String>)

    @Serializable
    data class ErrorMessages(val unreadable: String, val notPositive: String)
}

internal val quantityData: QuantityData = Json.decodeFromString(QUANTITY_JSON)

@Serializable
internal data class ShoppingData(
    // 名前と単位の文字数の上限。
    val maxNameLength: Int,
    val sync: Sync,
    val unitChips: UnitChips,
    val maxConversionMemoriesPerItem: Int,
    val purchaseAmount: PurchaseAmount,
    val stores: Stores,
    val bulkAdd: BulkAdd,
    val branches: Branches,
    val errorMessages: ErrorMessages,
) {
    @Serializable
    data class Sync(val maxPushRecords: Int, val maxPushRounds: Int, val maxUnackedChangeIds: Int)

    @Serializable
    data class UnitChips(val max: Int, val fallbackUnits: List<String>)

    // 購入の確定で、在庫に入れる量を聞く欄。
    @Serializable
    data class PurchaseAmount(val countUnits: List<String>, val stockUnitHint: String, val errorMessages: PurchaseAmountErrorMessages)

    @Serializable
    data class PurchaseAmountErrorMessages(val unitRequired: String, val quantityRequired: String, val stockUnitMismatch: String)

    @Serializable
    data class Stores(val max: Int, val maxNameLength: Int, val errorMessages: StoreErrorMessages)

    // 「まとめて追加」の文と、候補の数。
    @Serializable
    data class BulkAdd(
        val label: String,
        val hint: String,
        val placeholder: String,
        val unknownStoresHint: String,
        val emptyPreview: String,
        val maxSuggestions: Int,
        val minStoreSuggestions: Int,
    )

    @Serializable
    data class Branches(
        val max: Int,
        val maxConditionLength: Int,
        val maxLabelLength: Int,
        val defaultCondition: String,
        val errorMessages: BranchErrorMessages,
    )

    @Serializable
    data class BranchErrorMessages(
        val conditionRequired: String,
        val conditionTooLong: String,
        val labelTooLong: String,
        val tooMany: String,
    )

    @Serializable
    data class StoreErrorMessages(
        val nameRequired: String,
        val nameTooLong: String,
        val duplicate: String,
        val tooMany: String,
    )

    @Serializable
    data class ErrorMessages(val nameRequired: String)
}

internal val shoppingData: ShoppingData = Json.decodeFromString(SHOPPING_JSON)

@Serializable
internal data class ApiErrorsData(val accountErrorCodes: Set<String>, val serverErrorCodes: Set<String>)

internal val apiErrorsData: ApiErrorsData = Json.decodeFromString(API_ERRORS_JSON)

@Serializable
internal data class InventoryData(
    val longLifePantryDays: Int,
    // 「使った」「買い足した」で打った量を、食材と単位ごとに覚える数。
    val maxRememberedAmounts: Int,
    val learnedExpiry: LearnedExpiryRules,
    val unconvertibleAmountMessage: String,
    // 数え方の呼び方（並びは、選ぶ欄の順）。
    val trackingModeLabels: Map<InventoryTrackingMode, String>,
    // 数え方の違いの説明。
    val trackingModeHints: Map<InventoryTrackingMode, String>,
    val displayName: DisplayNameRules,
    // 自分で決める、在庫の単位の呼び名の長さ。
    val maxStockUnitLabelLength: Int,
    val registration: Registration,
    val purchaseUnit: PurchaseUnitRules,
    val purchaseSyncMessages: PurchaseSyncMessages,
) {
    // 在庫の一覧に出す呼び名。
    @Serializable
    data class DisplayNameRules(val maxLength: Int, val tooLongMessage: String)

    // 入れた期限から覚える日数（食材ごとに、直近の maxEntries 件。maxDays より先は、入力ミスとみなす）。
    @Serializable
    data class LearnedExpiryRules(val maxEntries: Int, val maxDays: Int)

    // commonCountLabels は、カタログにない食材で選べる数え方。
    @Serializable
    data class Registration(val commonCountLabels: List<String>, val errorMessages: RegistrationErrorMessages)

    @Serializable
    data class RegistrationErrorMessages(val nameRequired: String)

    // ロットの換算（1個＝110g など）の入力。
    @Serializable
    data class PurchaseUnitRules(val maxQuantity: Double, val maxCandidates: Int, val errorMessages: PurchaseUnitErrorMessages)

    @Serializable
    data class PurchaseUnitErrorMessages(
        val unreadable: String,
        val tooLarge: String,
        val labelRequired: String,
        val labelTooLong: String,
        val quantityUnitRequired: String,
        val quantityUnitTooLong: String,
        val notConvertible: String,
    )

    @Serializable
    data class PurchaseSyncMessages(val offline: String, val account: String, val server: String, val rejected: String)
}

internal val inventoryData: InventoryData = Json.decodeFromString(INVENTORY_JSON)

@Serializable
internal data class InventoryListData(
    val zones: List<Zone>,
    val groupByOptions: List<GroupByOption>,
    val expiryGroups: List<DaysGroup>,
    val noExpiryGroup: Group,
    val addedGroups: List<DaysGroup>,
    val notStockedGroup: Group,
    val kanaRows: List<KanaRow>,
    val otherKana: String,
    val noCategoryGroup: Group,
    val useSoonLimit: Int,
    val expiryLevels: List<ExpiryLevelRange>,
    val expiryBadgeTexts: ExpiryBadgeTexts,
    val expiryKindLabels: Map<ExpiryKind, String>,
    val storageLabels: Map<InventoryStorage, String>,
    val spokenUnits: Map<String, String>,
) {
    @Serializable
    data class Zone(val id: InventoryZone, val label: String)

    @Serializable
    data class GroupByOption(val value: InventoryGroupBy, val label: String)

    @Serializable
    data class Group(val id: String, val label: String)

    // maxDays 日以内なら入る（上から順に見る。null は、残りすべて）。
    @Serializable
    data class DaysGroup(val id: String, val label: String, val maxDays: Int?)

    @Serializable
    data class KanaRow(val label: String, val characters: String)

    @Serializable
    data class ExpiryLevelRange(val level: ExpiryLevel, val maxDays: Int)

    @Serializable
    data class ExpiryBadgeTexts(val expired: String, val today: String, val tomorrow: String, val days: String)
}

internal val inventoryListData: InventoryListData by lazy { Json.decodeFromString(INVENTORY_LIST_JSON) }

// TS から書き出した正規表現。
@Serializable
internal data class Pattern(val source: String, val ignoreCase: Boolean) {
    val regex: Regex by lazy { if (ignoreCase) Regex(source, RegexOption.IGNORE_CASE) else Regex(source) }
}

// 材料の行・買い物のメモの読み方（正規表現と単位の表）。正本は Web の TS。
@Serializable
internal data class IngredientLineData(val kanjiNumber: KanjiNumber, val ingredientLine: IngredientLine, val shoppingMemo: ShoppingMemo) {
    @Serializable
    data class KanjiNumber(val digitValues: Map<String, Int>, val patterns: Patterns) {
        @Serializable
        data class Patterns(val number: Pattern, val mixed: Pattern, val fraction: Pattern)
    }

    @Serializable
    data class IngredientLine(val unitAliases: Map<String, String>, val ratioWords: Map<String, Double>, val patterns: Patterns) {
        @Serializable
        data class Patterns(
            val kanjiAmounts: List<Pattern>,
            val measuredAmounts: List<Pattern>,
            val ratioWord: Pattern,
            val bareFraction: Pattern,
            val descriptiveAmount: Pattern,
            val trailingSupplement: Pattern,
            val unit: Pattern,
            val quantity: Pattern,
            val range: Pattern,
            val rangeCapture: Pattern,
            // 括弧の中身の全体が、1つの分量か。
            val standaloneAmounts: List<Pattern>,
        )
    }

    @Serializable
    data class ShoppingMemo(val recipeOnlyUnits: Set<String>, val defaultUnit: String, val patterns: Patterns) {
        @Serializable
        data class Patterns(val headingDecoration: Pattern, val times: Pattern, val unitless: Pattern, val inlineStore: Pattern)
    }
}

internal val ingredientLineData: IngredientLineData by lazy { Json.decodeFromString(INGREDIENT_LINE_JSON) }

@Serializable
internal data class RecipeData(
    // 公開用のタグ（語の一覧の順）。
    val publicTagCategories: List<TagCategory>,
    // みんなのレシピで、一度に絞り込みに使えるタグの数。
    val maxSearchTags: Int,
    val visibilityLabels: Map<RecipeVisibility, String>,
    val search: Search,
    val link: Link,
    val linkedRecipe: LinkedRecipe,
    // もとのレシピの、変わった部分の名前。
    val snapshotSectionLabels: Map<String, String>,
    val `yield`: Yield,
    val scaleWeights: List<ScaleWeight>,
    val scaledAmountUnits: ScaledAmountUnits,
    // 数の前に置く単位（大さじなど）。
    val leadingUnits: List<String>,
    val shopping: Shopping,
    val cookMessages: CookMessages,
    val listMessages: ListMessages,
    val unlistedShare: UnlistedShare,
    val unlockMessages: UnlockMessages,
    val ownerMessages: RecipeOwnerMessages,
    val editor: RecipeEditorData,
    val completion: RecipeCompletionRules,
    val parentMerge: ParentMergeData,
) {
    val publicTags: List<Tag> get() = publicTagCategories.flatMap { it.tags }

    @Serializable
    data class TagCategory(val label: String, val tags: List<Tag>)

    // 限定公開の共有の文から、パスフレーズを読むための決まり。
    @Serializable
    data class UnlistedShare(val passphraseKey: String, val passphraseLabel: String, val passphraseCharacterClass: String, val shareText: String)

    @Serializable
    data class UnlockMessages(
        val title: String,
        val hint: String,
        val empty: String,
        val wrong: String,
        val locked: String,
        val failed: String,
    )

    // {query} は、使うときに差し込む。
    @Serializable
    data class ListMessages(
        val noQueryMatch: String,
        val noConditionMatch: String,
        val noMakeable: String,
        val noTagMatch: String,
        val noPublicRecipe: String,
        val moreIngredients: String,
        val makeableFilter: String,
        val comparing: String,
        val compareFailed: String,
    )

    // {…} は、使うときに差し込む。
    @Serializable
    data class CookMessages(
        val invalidQuantity: String,
        val notConvertible: String,
        val overStock: String,
        val corrected: String,
        val unreturnedProduction: String,
    )

    // limits は、買い物メモへの計画を頼むときに、サーバーに送れる数。
    @Serializable
    data class Shopping(
        val limits: Limits,
        val amountModes: List<Option<RecipeShoppingChoice.AmountMode>>,
        val duplicateModes: List<Option<RecipeShoppingChoice.DuplicateMode>>,
    ) {
        @Serializable
        data class Limits(val maxMemoItems: Int, val maxUsualAmounts: Int)

        @Serializable
        data class Option<T>(val value: T, val label: String)
    }

    @Serializable
    data class Yield(val maxWanted: Double, val patterns: Patterns) {
        @Serializable
        data class Patterns(val number: Pattern, val dimensionAfter: Pattern, val dimensionBefore: Pattern, val rangeBefore: Pattern)
    }

    // batchUnits は、数をそのまま「何回分」と読む単位。
    @Serializable
    data class LinkedRecipe(val batchUnits: List<String>, val maxTargets: Int, val initiallyOpenDepth: Int)

    @Serializable
    data class ScaleWeight(val weight: Double, val label: String)

    @Serializable
    data class ScaledAmountUnits(val smallDecimal: List<String>, val largeDecimal: List<String>, val count: List<String>)

    @Serializable
    data class Tag(val id: String, val label: String)

    @Serializable
    data class Search(val maxQueryLength: Int, val maxTerms: Int, val maxTermLength: Int)

    // missingText は、リンク先が見つからないときの文字。
    @Serializable
    data class Link(val labelMaxLength: Int, val pattern: Pattern, val missingText: String)
}

internal val recipeData: RecipeData by lazy { Json.decodeFromString(RECIPE_JSON) }

// アイコンの線（24×24 の SVG の path）。名前は Web と同じ。
val iconPaths: Map<String, String> by lazy { Json.decodeFromString(ICONS_JSON) }

// 文言の {max} に、上限を入れる。
internal fun String.withMax(max: Int): String = replace("{max}", max.toString())

// 通報のフォーム。
@Serializable
internal data class ReportData(val recipe: ReportForm, val userName: ReportForm, val failedMessage: String)

internal val reportData: ReportData by lazy { Json.decodeFromString(REPORT_JSON) }
