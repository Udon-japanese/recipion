package app.recipion.shared.inventory

import app.recipion.shared.config.inventoryData
import app.recipion.shared.config.quantityData
import app.recipion.shared.ingredient.findIngredientCatalogEntry
import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.quantity.QuantityPreset
import app.recipion.shared.quantity.findMeasureUnit
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.quantity.formatQuantityInput
import app.recipion.shared.quantity.parseQuantityInput
import app.recipion.shared.quantity.round6
import app.recipion.shared.quantity.toBaseMeasureUnit
import app.recipion.shared.shopping.InventoryTrackingMode
import app.recipion.shared.shopping.StockUnitCode
import kotlinx.serialization.Serializable

// 買い物メモを通さずに、在庫に追加する。Web の use-inventory-registration.ts と同じ決まり。

// 在庫に追加する中身（POST /api/v1/inventory/items）。
@Serializable
data class InventoryRegistration(
    // 同じ取引 ID は、何度送っても、サーバーは1回だけ足す。
    val transactionId: String,
    val ingredientName: String,
    val stockUnitCode: StockUnitCode,
    val stockUnitLabel: String,
    val trackingMode: InventoryTrackingMode,
    val categoryId: String?,
    // 0 は、食材だけを追加する。
    val initialQuantity: Double,
    // 量を数えない食材を「ある」にする。
    val markAsAvailable: Boolean,
    val lot: InventoryLotInput,
)

// 在庫の単位と、量を打つ単位（g の食材を kg で打つ、など）。
data class RegistrationUnit(val stock: StockUnit, val inputLabel: String = stock.label)

private val initialUnit = RegistrationUnit(StockUnit(StockUnitCode.Gram, defaultLabel(StockUnitCode.Gram)))
private val initialTrackingMode = InventoryTrackingMode.Estimated

val trackingModeOptions: List<Pair<InventoryTrackingMode, String>> get() = inventoryData.trackingModeLabels.toList()

private fun defaultLabel(code: StockUnitCode): String = quantityData.defaultStockUnitLabels.getValue(code)

private fun StockUnit.withLargerUnit(): List<RegistrationUnit> {
    val larger = findMeasureUnit(label)?.takeIf { code != StockUnitCode.Count && !it.isLarger }?.counterpart

    return listOfNotNull(RegistrationUnit(this), larger?.let { RegistrationUnit(this, it) })
}

// 入力中の、在庫に追加する食材。
data class InventoryRegistrationDraft(
    val name: String = "",
    val quantityText: String = "",
    private val chosenUnit: RegistrationUnit = initialUnit,
    // 単位の呼び名を、自分で決める。
    private val isCustomUnitChosen: Boolean = false,
    val customUnitLabel: String = "",
    val trackingMode: InventoryTrackingMode = initialTrackingMode,
    private val chosenCategoryId: String? = null,
    private val isCategoryChosen: Boolean = false,
    // 自分で選んだ単位・数え方は、カタログにない名前に直しても残す。
    private val isUnitChosen: Boolean = false,
    private val isTrackingModeChosen: Boolean = false,
    // 在庫にすでにある、同じ食材。単位とカテゴリは、在庫に合わせる（違う単位の数を、その単位の数として足さない）。
    private val existing: InventoryItem? = null,
    // null は、触っていない（目安のまま）。触ったら、食材名を変えても上書きしない。
    private val chosenExpiry: ExpiryDraft? = null,
    private val typedPurchaseUnit: PurchaseUnitDraft = PurchaseUnitDraft(),
    // 買い物メモの換算の記憶（新しい順）。
    private val rememberedPurchaseUnits: List<PurchaseUnit> = emptyList(),
    // 前に入れた期限から覚えた、買った日からの日数。
    private val learnedDays: Int? = null,
) {
    private val entry get() = findIngredientCatalogEntry(name)

    val isPresence: Boolean get() = trackingMode == InventoryTrackingMode.Presence

    val isInStock: Boolean get() = existing != null

    // カタログの食材の単位は、カタログにあるものだけ。
    val allowsCustomUnit: Boolean get() = existing == null && entry == null

    val isCustomUnit: Boolean get() = isCustomUnitChosen && allowsCustomUnit

    val unitOptions: List<RegistrationUnit>
        get() = (existing?.let { listOf(it.stockUnit) } ?: listRegistrationUnits(name)).flatMap { it.withLargerUnit() }

    val unit: RegistrationUnit
        get() = when {
            existing != null -> chosenUnit.takeIf { it.stock == existing.stockUnit } ?: RegistrationUnit(existing.stockUnit)
            isCustomUnit -> RegistrationUnit(StockUnit(StockUnitCode.Count, customUnitLabel.trim().ifEmpty { quantityData.genericCountUnit }))
            else -> chosenUnit
        }

    private val unitScale: Double
        get() = if (unit.inputLabel == unit.stock.label) 1.0 else quantityData.largerMeasureFactor.toDouble()

    // よく使う数量。在庫の単位と違うものは、欄に入れると別の量になるので出さない。
    val presets: List<QuantityPreset>
        get() = entry?.presets.orEmpty()
            .filter { unit.stock == StockUnit(it.inventoryConversion.stockUnitCode, it.inventoryConversion.stockUnitLabel) }
            .map { QuantityPreset(it.label, formatQuantityInput(it.quantity * it.inventoryConversion.stockQuantityPerInputUnit / unitScale)) }

    val categoryId: String?
        get() = when {
            existing != null -> existing.categoryId ?: inferItemCategory(existing.name)
            isCategoryChosen -> chosenCategoryId
            else -> inferItemCategory(name)
        }

    val isCategoryAutomatic: Boolean get() = !isInStock && !isCategoryChosen && categoryId != null

    fun expiry(today: String): ExpiryDraft =
        chosenExpiry ?: if (name.isBlank()) {
            ExpiryDraft()
        } else {
            estimateExpiry(name, categoryId, acquiredOn = today, personalExpiryOf(existing, learnedDays))
        }

    fun changeExpiry(today: String, change: (ExpiryDraft) -> ExpiryDraft) = copy(chosenExpiry = change(expiry(today)))

    // 個数の食材の換算は「1個＝110g」の形で、呼び名は在庫の単位。
    val isPurchaseUnitLabelFixed: Boolean get() = unit.stock.code == StockUnitCode.Count

    val purchaseUnit: PurchaseUnitDraft
        get() = if (isPurchaseUnitLabelFixed) typedPurchaseUnit.copy(label = unit.stock.label) else typedPurchaseUnit

    // 前の換算。在庫のロット、買い物メモの記憶の順。
    val purchaseUnitCandidates: List<PurchaseUnit>
        get() = (existing?.lots.orEmpty().sortedByDescending { it.createdAt }.mapNotNull { it.purchaseUnit } + rememberedPurchaseUnits)
            .distinct()
            .take(inventoryData.purchaseUnit.maxCandidates)
            .filter { (!isPurchaseUnitLabelFixed || it.label == unit.stock.label) && it.fits(unit.stock) }

    fun withPurchaseUnit(draft: PurchaseUnitDraft) = copy(typedPurchaseUnit = draft)

    internal fun rename(name: String, items: List<InventoryItem>): InventoryRegistrationDraft {
        // 覚えた日数は、記憶を読み終えるまで、前の名前のものを残さない。
        val renamed = copy(name = name, learnedDays = null).withExisting(items)
        val entry = findIngredientCatalogEntry(name)

        if (entry != null) {
            return renamed.copy(
                chosenUnit = RegistrationUnit(StockUnit(entry.stockUnitCode, defaultLabel(entry.stockUnitCode))),
                isCustomUnitChosen = false,
                trackingMode = entry.defaultTrackingMode,
            )
        }

        val keepsUnit = isUnitChosen && (isCustomUnitChosen || chosenUnit.stock in listRegistrationUnits(name))

        return renamed.copy(
            chosenUnit = if (keepsUnit) chosenUnit else initialUnit,
            isCustomUnitChosen = keepsUnit && isCustomUnitChosen,
            trackingMode = if (isTrackingModeChosen) trackingMode else initialTrackingMode,
        )
    }

    internal fun withExisting(items: List<InventoryItem>) =
        copy(existing = if (name.isBlank()) null else items.findIngredient(name))

    // 重さ・体積は、最後に選んだ方（kg・L）で打てるようにする。
    internal fun withMemory(memory: AmountMemory): InventoryRegistrationDraft {
        val conversion = typedPurchaseUnit

        return copy(
            chosenUnit = if (isCustomUnitChosen) chosenUnit else unit.copy(inputLabel = memory.preferredUnit(unit.inputLabel)),
            typedPurchaseUnit = if (conversion.quantityText.isBlank()) {
                conversion.copy(quantityUnitLabel = memory.preferredUnit(toBaseMeasureUnit(conversion.quantityUnitLabel)))
            } else {
                conversion
            },
            rememberedPurchaseUnits = memory.purchaseUnits,
            learnedDays = memory.learnedDays,
        )
    }

    fun withUnit(unit: RegistrationUnit) = copy(chosenUnit = unit, isCustomUnitChosen = false, isUnitChosen = true)

    fun withCustomUnit(label: String = customUnitLabel) = copy(customUnitLabel = label, isCustomUnitChosen = true, isUnitChosen = true)

    fun withTrackingMode(mode: InventoryTrackingMode) = copy(trackingMode = mode, isTrackingModeChosen = true)

    fun withCategory(categoryId: String?) = copy(chosenCategoryId = categoryId, isCategoryChosen = true)

    // 追加したあとの、次の入力（数え方は、続けて追加しやすいように残す）。
    internal fun next() = InventoryRegistrationDraft(trackingMode = trackingMode, isTrackingModeChosen = isTrackingModeChosen)

    // 追加できない理由（画面に出す文）。追加できるなら null。
    fun errorMessage(): String? = when {
        name.isBlank() -> inventoryData.registration.errorMessages.nameRequired
        isPresence -> null
        isCustomUnit && customUnitLabel.trim().length > inventoryData.maxStockUnitLabelLength ->
            "単位の呼び名は${inventoryData.maxStockUnitLabelLength}文字までで入力してください"
        quantityText.isNotBlank() && parseQuantityInput(quantityText) == null -> quantityData.errorMessages.unreadable
        else -> (purchaseUnit.parse(unit.stock) as? PurchaseUnitInput.Invalid)?.message
    }

    // errorMessage() が null の入力だけに使う。
    internal fun toRegistration(transactionId: String, today: String) = InventoryRegistration(
        transactionId = transactionId,
        ingredientName = name.trim(),
        stockUnitCode = unit.stock.code,
        stockUnitLabel = unit.stock.label,
        trackingMode = trackingMode,
        categoryId = categoryId,
        initialQuantity = if (isPresence) 0.0 else round6((parseQuantityInput(quantityText) ?: 0.0) * unitScale),
        markAsAvailable = isPresence,
        lot = expiry(today).toLot(
            acquiredOn = today,
            purchaseUnit = if (isPresence) null else (purchaseUnit.parse(unit.stock) as? PurchaseUnitInput.Valid)?.unit,
        ),
    )
}

// 追加するときに選べる単位。よく使う数量のある食材は、サーバーがカタログの単位に固定する。
internal fun listRegistrationUnits(name: String): List<StockUnit> {
    val entry = findIngredientCatalogEntry(name)
    val weight = StockUnit(StockUnitCode.Gram, defaultLabel(StockUnitCode.Gram))
    val volume = StockUnit(StockUnitCode.Milliliter, defaultLabel(StockUnitCode.Milliliter))

    if (entry == null) {
        return listOf(weight, volume) + inventoryData.registration.commonCountLabels.map { StockUnit(StockUnitCode.Count, it) }
    }

    val standard = StockUnit(entry.stockUnitCode, defaultLabel(entry.stockUnitCode))

    if (entry.presets.isNotEmpty()) return listOf(standard)

    val counts = entry.unitWeights.map { StockUnit(StockUnitCode.Count, it.unit) }

    return listOfNotNull(
        weight.takeIf { standard == weight || entry.density != null || counts.isNotEmpty() },
        volume.takeIf { standard == volume || entry.density != null },
    ) + (counts + listOfNotNull(standard.takeIf { it.code == StockUnitCode.Count })).distinct()
}

// 「入れたもの」に並べる文（「卵 6個」。量がなければ、名前だけ）。
internal fun InventoryRegistration.addedLabel(): String =
    if (initialQuantity == 0.0) ingredientName else "$ingredientName ${formatAmountForUnit(initialQuantity, stockUnitLabel)}"

// 在庫に追加するシート。閉じても、入力は残す。
data class InventoryRegistrationSheet(
    val draft: InventoryRegistrationDraft = InventoryRegistrationDraft(),
    val isOpen: Boolean = false,
    val isSubmitting: Boolean = false,
    // 開いている間に追加したもの。
    val added: List<String> = emptyList(),
    val errorMessage: String? = null,
)
