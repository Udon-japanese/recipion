package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryListData
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

// 入れた分（ロット）の一覧と編集。Web の item-panel.tsx・lot-editor.tsx と同じ決まり。

// POST /api/v1/inventory/lots/update
@Serializable
data class UpdateInventoryLot(
    val lotId: String,
    val expiresOn: String?,
    val expirySource: ExpirySource?,
    val expiryKind: ExpiryKind?,
    val storage: InventoryStorage?,
    // 保存方法と期限の種類を、この食材の初期値にする。
    val saveAsIngredientDefault: Boolean,
    // 直したときだけ送る。送らない（null）と「そのまま」、JSON の null を送ると「換算なし」になる。
    val purchaseUnit: JsonElement? = null,
) : InventoryItemChange

// 内訳の1行。
data class InventoryLotLine(
    val lotId: String,
    // 「10/1に入れた分」。
    val label: String,
    // 「冷蔵・3個（330g）」。
    val stockLabel: String,
    // 「1個＝110g・賞味期限 約 1/5」。
    val detailLabel: String,
    val badge: ExpiryBadge?,
)

fun InventoryPanel.lotLines(today: String): List<InventoryLotLine> = item.lots.map { lot ->
    val storage = lot.storage?.let(inventoryListData.storageLabels::get)

    InventoryLotLine(
        lotId = lot.id,
        label = lot.label,
        stockLabel = listOfNotNull(storage, if (isPresence) null else amountLabelOf(listOf(lot))).joinToString("・"),
        detailLabel = listOfNotNull(if (isPresence) null else lot.purchaseUnit?.describe(), lot.expiryLabel).joinToString("・"),
        badge = lot.expiryBadge(today),
    )
}

internal val InventoryLot.label: String get() = "${formatShortDate(acquiredOn)}に入れた分"

private val InventoryLot.expiryLabel: String?
    get() {
        if (expiresOn == null) return if (expiryKind == ExpiryKind.None) "期限なし" else null

        val kind = expiryKind?.takeIf { it != ExpiryKind.None }?.let(inventoryListData.expiryKindLabels::get) ?: "期限"

        return "$kind ${if (isExpiryEstimated) "約 " else ""}${formatShortDate(expiresOn)}"
    }

private fun formatShortDate(date: String): String = date.split('-').drop(1).joinToString("/") { "${it.toInt()}" }

fun InventoryPanel.editForm(lotId: String): InventoryItemForm.EditLot? = item.lots.find { it.id == lotId }?.let { editFormOf(item, it) }

private fun editFormOf(item: InventoryItem, lot: InventoryLot) = InventoryItemForm.EditLot(
    lot = lot,
    expiry = ExpiryDraft(
        expiresOn = lot.expiresOn,
        kind = lot.expiryKind ?: item.defaultExpiryKind,
        storage = lot.storage ?: item.defaultStorage,
        isEstimated = lot.isExpiryEstimated,
    ),
    purchaseUnit = lot.purchaseUnit?.toDraft() ?: item.stockUnit.emptyPurchaseUnitDraft(),
)

internal fun InventoryItemForm.EditLot.toResult(item: InventoryItem): InventoryItemFormResult {
    val initial = editFormOf(item, lot)

    if (this == initial) return InventoryItemFormResult.Unchanged

    val unit = when (val input = purchaseUnit.parse(item.stockUnit)) {
        is PurchaseUnitInput.Invalid -> return InventoryItemFormResult.Invalid(input.message)
        is PurchaseUnitInput.Valid -> input.unit
    }
    val isUnitChanged = purchaseUnit != initial.purchaseUnit && unit != lot.purchaseUnit
    // 日付があるときの出所（入力・目安）は、在庫に追加するときと同じ。
    val entered = expiry.toLot(lot.acquiredOn)

    return InventoryItemFormResult.Valid(
        UpdateInventoryLot(
            lotId = lot.id,
            expiresOn = expiry.expiresOn,
            expirySource = entered.expirySource,
            // 日付がなくても、食材の初期値にすることがあるので、種類は選んだまま送る。
            expiryKind = expiry.kind,
            storage = expiry.storage,
            saveAsIngredientDefault = savesAsDefault,
            purchaseUnit = if (isUnitChanged) Json.encodeToJsonElement(PurchaseUnit.serializer().nullable, unit) else null,
        ),
        enteredExpiry = entered.takeIf { expiry.expiresOn != lot.expiresOn },
        decidedUnit = unit.takeIf { isUnitChanged },
    )
}
