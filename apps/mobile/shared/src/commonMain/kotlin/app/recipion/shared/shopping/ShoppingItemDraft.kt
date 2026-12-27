package app.recipion.shared.shopping

import app.recipion.shared.config.quantityData
import app.recipion.shared.config.shoppingData
import app.recipion.shared.itemcategory.inferItemCategory
import app.recipion.shared.quantity.formatQuantity
import app.recipion.shared.quantity.parseQuantityInput

// 入力中の1項目（足す・直すの両方で使う）。数量は、打った文字のまま持つ。
data class ShoppingItemDraft(
    val name: String = "",
    val quantityText: String = "1",
    val unitLabel: String = "",
    val categoryId: String? = null,
    val isCategoryManual: Boolean = false,
    // 自分で決めた欄は、名前を打ち直しても、前の買い方で埋め直さない。
    val isAmountChosen: Boolean = false,
)

fun draftOf(item: ShoppingItem): ShoppingItemDraft =
    ShoppingItemDraft(
        name = item.name,
        quantityText = formatQuantity(item.quantity, grouping = false),
        unitLabel = item.unitLabel.orEmpty(),
        categoryId = item.categoryId,
        isCategoryManual = item.categoryAssignment == CategoryAssignment.Manual,
        isAmountChosen = true,
    )

// 名前を変える。自分で決めていない欄は、前の買い方（なければ、初期値とカタログからの推定）で埋める。
// memory は、足すときだけ渡す（直すときは、カテゴリの推定だけをやり直す）。
fun ShoppingItemDraft.rename(name: String, memory: ShoppingItemMemory? = null): ShoppingItemDraft {
    val amountFilled = if (isAmountChosen) {
        copy(name = name)
    } else {
        copy(
            name = name,
            quantityText = memory?.let { formatQuantity(it.quantity, grouping = false) } ?: "1",
            unitLabel = memory?.unitLabel.orEmpty(),
        )
    }

    if (isCategoryManual) return amountFilled

    return amountFilled.copy(categoryId = if (memory != null) memory.categoryId else inferItemCategory(name))
}

fun ShoppingItemDraft.withQuantity(text: String): ShoppingItemDraft = copy(quantityText = text, isAmountChosen = true)

fun ShoppingItemDraft.withUnit(unit: String): ShoppingItemDraft = copy(unitLabel = unit, isAmountChosen = true)

fun ShoppingItemDraft.withCategory(categoryId: String?): ShoppingItemDraft =
    copy(categoryId = categoryId, isCategoryManual = true)

// 保存できない理由（画面に出す文）。保存できるなら null。
fun ShoppingItemDraft.errorMessage(): String? {
    val quantity = parseQuantityInput(quantityText)

    return when {
        name.isBlank() -> shoppingData.errorMessages.nameRequired
        name.trim().length > shoppingData.maxNameLength -> "名前は${shoppingData.maxNameLength}文字までで入力してください"
        unitLabel.trim().length > shoppingData.maxNameLength -> "単位は${shoppingData.maxNameLength}文字までで入力してください"
        quantity == null || !quantity.isFinite() -> quantityData.errorMessages.unreadable
        quantity <= 0 -> quantityData.errorMessages.notPositive
        else -> null
    }
}

// 入力の内容を、項目に当てる。errorMessage() が null の入力だけに使う。
// 在庫への換算：名前と単位が同じ間は、今の換算を保つ。変わったら、その食材と単位の記憶にあるもの（なければ null。買ったときに決める）。
internal fun ShoppingItemDraft.applyTo(item: ShoppingItem, memo: ShoppingMemoData, now: String): ShoppingItem {
    val nextName = name.trim()
    val nextUnit = unitLabel.trim().ifEmpty { null }
    val keptConversion = item.inventoryConversion.takeIf { nextName == item.name && nextUnit == item.unitLabel }

    return item.copy(
        name = nextName,
        quantity = parseQuantityInput(quantityText) ?: item.quantity,
        unitLabel = nextUnit,
        inventoryConversion = keptConversion ?: memo.findConversion(nextName, nextUnit),
        categoryId = categoryId,
        categoryAssignment = when {
            categoryId == null -> null
            isCategoryManual -> CategoryAssignment.Manual
            else -> CategoryAssignment.Automatic
        },
        updatedAt = now,
    )
}
