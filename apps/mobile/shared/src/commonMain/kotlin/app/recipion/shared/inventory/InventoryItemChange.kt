package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable

// 在庫の食材を変える操作。サーバーは、一覧の項目のうち、変わった欄だけを返す。
sealed interface InventoryItemChange

// POST /api/v1/inventory/items/rename
@Serializable
data class RenameInventoryItem(val inventoryItemId: String, val displayName: String?) : InventoryItemChange

// POST /api/v1/inventory/items/category
@Serializable
data class SetInventoryItemCategory(val inventoryItemId: String, val categoryId: String?) : InventoryItemChange

// POST /api/v1/inventory/items/tracking-mode
@Serializable
data class ChangeTrackingMode(
    val inventoryItemId: String,
    val trackingMode: InventoryTrackingMode,
    // 数えない食材は量を持たないので、数え始めるときに、いまの量を送る。
    val currentQuantity: Double? = null,
) : InventoryItemChange

// 食材のパネルで、量の代わりに開くフォーム。
sealed interface InventoryItemForm {
    // 空なら、食材の名前に戻す。
    data class Rename(val text: String) : InventoryItemForm

    data class Category(val categoryId: String?) : InventoryItemForm

    data class Tracking(val mode: InventoryTrackingMode, val quantityText: String = "") : InventoryItemForm {
        val hint: String get() = inventoryData.trackingModeHints.getValue(mode)

        fun asksQuantity(item: InventoryItem): Boolean =
            item.trackingMode == InventoryTrackingMode.Presence && mode != InventoryTrackingMode.Presence
    }

    // 入れた分（ロット）を直す。開いている間は、「使った」「買い足した」も、この分だけにする。
    data class EditLot(
        val lot: InventoryLot,
        val expiry: ExpiryDraft,
        val purchaseUnit: PurchaseUnitDraft,
        val savesAsDefault: Boolean = false,
    ) : InventoryItemForm {
        val label: String get() = lot.label
    }

    // 在庫の単位を変える。入れた分ごとに、新しい単位での量を確かめる。
    data class ChangeUnit(
        val item: InventoryItem,
        val options: List<StockUnit>,
        val allowsCustom: Boolean,
        // null は「その他」。
        val chosen: StockUnit? = null,
        val customLabel: String = "",
        // ロットごとの、新しい単位での量（入力欄の文字のまま）。
        val quantities: Map<String, String> = emptyMap(),
    ) : InventoryItemForm {
        val unit: StockUnit?
            get() = chosen ?: customLabel.trim().ifEmpty { null }?.takeIf { allowsCustom }?.let { StockUnit(StockUnitCode.Count, it) }

        // 換算した目安を入れ直す（呼び名を自分で決めるときは、換算できない）。
        fun choose(unit: StockUnit?) = copy(
            chosen = unit,
            quantities = if (unit == null) {
                emptyMap()
            } else {
                item.lots.associate { it.id to estimateStockUnitQuantity(item.name, it.quantity, item.stockUnit, unit) }
            },
        )

        fun withQuantity(lotId: String, text: String) = copy(quantities = quantities + (lotId to text))

        val hasEstimate: Boolean get() = quantities.values.any { it.isNotEmpty() }
    }
}

fun InventoryItem.renameForm() = InventoryItemForm.Rename(displayName.orEmpty())

fun InventoryItem.categoryForm() = InventoryItemForm.Category(resolvedCategoryId)

fun InventoryItem.trackingForm() = InventoryItemForm.Tracking(trackingMode)

internal sealed interface InventoryItemFormResult {
    data class Valid(
        val change: InventoryItemChange,
        // 次の目安のために覚える、入れた期限。
        val enteredExpiry: InventoryLotInput? = null,
        // 買い物メモの候補にもなるように覚える、決めた換算。
        val decidedUnit: PurchaseUnit? = null,
    ) : InventoryItemFormResult

    data object Unchanged : InventoryItemFormResult

    data class Invalid(val message: String) : InventoryItemFormResult
}

internal fun InventoryItemForm.toChange(item: InventoryItem): InventoryItemFormResult {
    val change = when (this) {
        is InventoryItemForm.Rename -> {
            val rules = inventoryData.displayName
            val name = text.trim()

            if (name.length > rules.maxLength) {
                return InventoryItemFormResult.Invalid(rules.tooLongMessage.replace("{max}", "${rules.maxLength}"))
            }
            RenameInventoryItem(item.id, name.ifEmpty { null })
        }
        is InventoryItemForm.Category -> SetInventoryItemCategory(item.id, categoryId)
        is InventoryItemForm.Tracking -> {
            val quantity = when {
                !asksQuantity(item) -> null
                quantityText.isBlank() -> 0.0
                else -> parseQuantityInput(quantityText) ?: return InventoryItemFormResult.Invalid(quantityData.errorMessages.unreadable)
            }

            ChangeTrackingMode(item.id, mode, quantity)
        }
        is InventoryItemForm.EditLot -> return toResult(item)
        is InventoryItemForm.ChangeUnit -> return toResult()
    }

    return InventoryItemFormResult.Valid(change)
}

internal val InventoryItemForm.failureMessage: String
    get() = when (this) {
        is InventoryItemForm.Rename -> "名前を変更できませんでした。"
        is InventoryItemForm.Category -> "カテゴリを変更できませんでした。"
        is InventoryItemForm.Tracking -> "数え方を変更できませんでした。"
        is InventoryItemForm.EditLot -> "入れた分を直せませんでした。"
        is InventoryItemForm.ChangeUnit -> "単位を変更できませんでした。"
    }
