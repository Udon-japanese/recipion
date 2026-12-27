package app.recipion.shared.recipe

import app.recipion.shared.api.gen.RecipeShoppingChoice
import app.recipion.shared.api.gen.RecipeShoppingNote
import app.recipion.shared.api.gen.RecipeShoppingPlan
import app.recipion.shared.api.gen.RecipeShoppingPlanRow
import app.recipion.shared.config.recipeData
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingItemDraft
import app.recipion.shared.shopping.ShoppingItemStatus
import app.recipion.shared.shopping.ShoppingMemoChange
import app.recipion.shared.shopping.ShoppingMemoData
import app.recipion.shared.shopping.createRememberedItem
import app.recipion.shared.shopping.findConversionMemory
import app.recipion.shared.shopping.isoTimestampNow
import app.recipion.shared.shopping.randomRecordId
import app.recipion.shared.shopping.visibleShoppingItems
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// レシピの材料を、買い物メモに入れる。在庫と比べて何をどれだけ入れるかは、サーバーが決める（Web と同じ計算）。
// ここでは、端末のメモを送り、返ってきた計画から選んだものを、メモに書く。

typealias AmountMode = RecipeShoppingChoice.AmountMode
typealias DuplicateMode = RecipeShoppingChoice.DuplicateMode

// 入れる量・メモに同じものがあるときの、選び方と名前。
val amountModeOptions: List<Pair<AmountMode, String>> get() = recipeData.shopping.amountModes.map { it.value to it.label }
val duplicateModeOptions: List<Pair<DuplicateMode, String>> get() = recipeData.shopping.duplicateModes.map { it.value to it.label }

@Serializable
data class RecipeShoppingRequest(
    val publicId: String,
    // 見ているできあがりの数（null は、レシピの量）。
    val wantedYield: Double?,
    val memoItems: List<MemoItem>,
    val usualAmounts: List<UsualAmount>,
) {
    @Serializable
    data class MemoItem(val id: String, val name: String, val quantity: Double, val unitLabel: String?)

    @Serializable
    data class UsualAmount(val nameKey: String, val quantity: Double, val unitLabel: String?)
}

internal fun recipeShoppingRequest(publicId: String, wantedYield: Double?, memo: ShoppingMemoData): RecipeShoppingRequest {
    val limits = recipeData.shopping.limits

    return RecipeShoppingRequest(
        publicId = publicId,
        wantedYield = wantedYield,
        memoItems = visibleShoppingItems(memo.items)
            .take(limits.maxMemoItems)
            .map { RecipeShoppingRequest.MemoItem(it.id, it.name, it.quantity, it.unitLabel) },
        usualAmounts = memo.itemMemories
            .sortedByDescending { it.usedAt }
            .take(limits.maxUsualAmounts)
            .map { RecipeShoppingRequest.UsualAmount(it.nameKey, it.quantity, it.unitLabel) },
    )
}

private val planJson = Json { ignoreUnknownKeys = true }

internal fun decodeRecipeShoppingPlan(body: String): RecipeShoppingPlan = planJson.decodeFromString(body)

// 1つの材料と、いまの選び方での結果。
data class RecipeShoppingRow(
    private val planned: RecipeShoppingPlanRow,
    private val choice: RecipeShoppingChoice,
    private val chosen: Boolean?,
) {
    val id: String get() = planned.id
    val name: String get() = planned.name
    val amountText: String? get() = planned.amountText
    val sectionTitle: String? get() = planned.sectionTitle
    val isOutOfStock: Boolean get() = planned.isOutOfStock
    val notes: List<RecipeShoppingNote> get() = planned.notes + choice.notes

    // メモのままにする材料は、選べない。
    val canCheck: Boolean get() = choice.action != RecipeShoppingChoice.Action.KEEP
    val isChecked: Boolean get() = canCheck && (chosen ?: choice.isRecommended)

    // メモに書く項目。書くまでの間に、ほかの端末で消した・買った項目は、変えない。
    internal fun itemOf(memo: ShoppingMemoData, now: String, createId: () -> String): ShoppingItem? =
        when (choice.action) {
            RecipeShoppingChoice.Action.KEEP -> null
            RecipeShoppingChoice.Action.UPDATE ->
                memo.items
                    .find { it.id == choice.memoItemId && it.status != ShoppingItemStatus.Purchased }
                    ?.copy(quantity = choice.quantity, updatedAt = now)
            RecipeShoppingChoice.Action.ADD -> {
                val draft = ShoppingItemDraft(
                    name = name,
                    unitLabel = choice.unitLabel.orEmpty(),
                    inventoryConversion = memo.findConversionMemory(name, choice.unitLabel)?.inventoryConversion,
                )

                createRememberedItem(draft, choice.quantity, memo, now, createId)
            }
        }
}

internal fun RecipeShoppingPlan.rowsFor(
    amountMode: AmountMode,
    duplicateMode: DuplicateMode,
    checks: Map<String, Boolean>,
): List<RecipeShoppingRow> = rows.mapNotNull { row ->
    row.choices
        .find { it.amountMode == amountMode && it.duplicateMode == duplicateMode }
        ?.let { RecipeShoppingRow(row, it, checks[row.id]) }
}

// 選んだ材料を、メモに入れる。新しい項目は、選んだ順に、一覧の最後に足す。
internal fun recipeShoppingChange(
    rows: List<RecipeShoppingRow>,
    memo: ShoppingMemoData,
    now: String = isoTimestampNow(),
    createId: () -> String = ::randomRecordId,
): ShoppingMemoChange =
    ShoppingMemoChange(
        put = rows.filter { it.isChecked }.fold(emptyList<ShoppingItem>()) { written, row ->
            written + listOfNotNull(row.itemOf(memo.copy(items = memo.items + written), now, createId))
        },
    )
