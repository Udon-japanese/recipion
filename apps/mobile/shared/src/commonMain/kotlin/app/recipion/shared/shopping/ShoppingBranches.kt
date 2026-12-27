package app.recipion.shared.shopping

import app.recipion.shared.config.shoppingData
import app.recipion.shared.config.withMax
import app.recipion.shared.quantity.formatAmountForUnit

// 条件つきのメモ：条件の材料が「どんな時に」当てはまるかで、2つのまとまり（Then・Else）のどちらを買うかが決まる。

// 画面に出す、1つの条件つきのメモ。
data class ShoppingBranchView(
    val branch: ShoppingBranch,
    // 見出しの文（例：イオンに合い挽き肉 200gが売っていたら）。
    val title: String,
    val conditionItem: ShoppingItem?,
    val thenItems: List<ShoppingItem>,
    val elseItems: List<ShoppingItem>,
) {
    // 条件の材料の店。
    val storeId: String? get() = conditionItem?.storeId
}

private fun ShoppingMemoData.branchItems(branchId: String, side: BranchSide): List<ShoppingItem> =
    items.filter { it.branchId == branchId && it.branchSide == side }.sortedBy { it.sortOrder }

fun listBranchViews(memo: ShoppingMemoData): List<ShoppingBranchView> =
    memo.branches.sortedBy { it.sortOrder }.map { branch ->
        val conditionItem = memo.branchItems(branch.id, BranchSide.Condition).firstOrNull()
        val storeName = memo.stores.find { it.id == conditionItem?.storeId }?.name

        ShoppingBranchView(
            branch = branch,
            title = describeBranchCondition(
                conditionItem?.let { describeBranchItem(it.name, it.quantity, it.unitLabel) },
                storeName,
                branch.condition,
            ),
            conditionItem = conditionItem,
            thenItems = memo.branchItems(branch.id, BranchSide.Then),
            elseItems = memo.branchItems(branch.id, BranchSide.Else),
        )
    }

// 数量が1で、単位もないときは、数量を書かない。
internal fun describeBranchItem(name: String, quantity: Double, unitLabel: String?): String =
    if (quantity == 1.0 && unitLabel == null) name else "$name ${formatAmountForUnit(quantity, unitLabel)}"

internal fun describeBranchCondition(item: String?, storeName: String?, condition: String): String =
    if (item == null) condition else storeName?.let { "${it}に" }.orEmpty() + "${item}が$condition"

// 条件（どんな時に）と、2つの場合の呼び名の入力。
data class ShoppingBranchFields(
    val condition: String = shoppingData.branches.defaultCondition,
    val thenLabel: String = "",
    val elseLabel: String = "",
) {
    fun errorMessage(): String? {
        val rules = shoppingData.branches
        val messages = rules.errorMessages

        return when {
            condition.isBlank() -> messages.conditionRequired
            condition.trim().length > rules.maxConditionLength -> messages.conditionTooLong.withMax(rules.maxConditionLength)
            maxOf(thenLabel.trim().length, elseLabel.trim().length) > rules.maxLabelLength ->
                messages.labelTooLong.withMax(rules.maxLabelLength)
            else -> null
        }
    }

    internal fun applyTo(branch: ShoppingBranch): ShoppingBranch =
        branch.copy(
            condition = condition.trim(),
            thenLabel = thenLabel.trim().ifEmpty { null },
            elseLabel = elseLabel.trim().ifEmpty { null },
        )
}

fun fieldsOf(branch: ShoppingBranch): ShoppingBranchFields =
    ShoppingBranchFields(branch.condition, branch.thenLabel.orEmpty(), branch.elseLabel.orEmpty())

// もう1つ作れない理由。作れるなら null。
fun tooManyBranchesError(memo: ShoppingMemoData): String? {
    val rules = shoppingData.branches

    return if (memo.branches.size >= rules.max) rules.errorMessages.tooMany.withMax(rules.max) else null
}

// 条件つきのメモと、その条件の材料を作る。errorMessage() が null の入力だけに使う。
fun createBranchChange(
    fields: ShoppingBranchFields,
    item: ShoppingItemDraft,
    memo: ShoppingMemoData,
    now: String = isoTimestampNow(),
    createId: () -> String = ::randomRecordId,
): ShoppingMemoChange {
    val branch = fields.applyTo(
        ShoppingBranch(createId(), "", null, null, memo.branches.maxOfOrNull { it.sortOrder + 1 } ?: 0, now),
    )

    return ShoppingMemoChange(
        put = listOf(branch, createShoppingItem(item, memo, now, createId).copy(branchId = branch.id, branchSide = BranchSide.Condition)),
    )
}

// 条件つきのメモを、中の項目ごと消す。
fun removeBranchChange(memo: ShoppingMemoData, branchId: String): ShoppingMemoChange =
    ShoppingMemoChange(delete = memo.branches.filter { it.id == branchId } + memo.items.filter { it.branchId == branchId })

/**
 * 条件が決まったとき、選んだ側を通常の項目にして一覧の最後へ置き、もう一方と条件つきのメモを消す。
 * 当てはまった（Then）ときは、条件の材料も買う。
 */
fun decideBranchChange(
    memo: ShoppingMemoData,
    branchId: String,
    side: BranchSide,
    now: String = isoTimestampNow(),
): ShoppingMemoChange {
    val branch = memo.branches.find { it.id == branchId } ?: return ShoppingMemoChange()
    val conditionItems = if (side == BranchSide.Then) memo.branchItems(branchId, BranchSide.Condition) else emptyList()
    val released = conditionItems + memo.branchItems(branchId, side)
    val start = memo.items.filter { it.branchId == null }.maxOfOrNull { it.sortOrder + 1 } ?: 0.0

    return ShoppingMemoChange(
        put = released.mapIndexed { index, item ->
            item.copy(branchId = null, branchSide = null, sortOrder = start + index, updatedAt = now)
        },
        delete = memo.items.filter { it.branchId == branchId && it !in released } + branch,
    )
}

// 決める前に戻す（通常の項目になったものも、元の側に戻す）。before は、決める前のメモ。
fun undoDecisionChange(before: ShoppingMemoData, branchId: String): ShoppingMemoChange =
    ShoppingMemoChange(put = before.branches.filter { it.id == branchId } + before.items.filter { it.branchId == branchId })
