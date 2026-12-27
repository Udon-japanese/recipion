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
    // チップ・前の買い方で決まった換算。null なら、保存するときに、食材と単位から決める。
    val inventoryConversion: InventoryConversion? = null,
    val categoryId: String? = null,
    val isCategoryManual: Boolean = false,
    // 買う店。null は「どこでも」。
    val storeId: String? = null,
    // 続けて足すときの、前回の店（「いつも買う店」がない食材に使う）。
    val carriedStoreId: String? = null,
    val isStoreChosen: Boolean = false,
    // 自分で決めた欄は、名前を打ち直しても、前の買い方で埋め直さない。
    val isAmountChosen: Boolean = false,
)

fun draftOf(item: ShoppingItem): ShoppingItemDraft =
    ShoppingItemDraft(
        name = item.name,
        quantityText = formatQuantity(item.quantity, grouping = false),
        unitLabel = item.unitLabel.orEmpty(),
        inventoryConversion = item.inventoryConversion,
        categoryId = item.categoryId,
        isCategoryManual = item.categoryAssignment == CategoryAssignment.Manual,
        storeId = item.storeId,
        isStoreChosen = true,
        isAmountChosen = true,
    )

// 足したあとの、次の入力（店は、前回のまま続ける）。
fun ShoppingItemDraft.next(): ShoppingItemDraft = ShoppingItemDraft(storeId = storeId, carriedStoreId = storeId)

// 名前を変える。自分で決めていない欄は、前の買い方（なければ、初期値とカタログからの推定）で埋める。
// memo は、足すときだけ渡す（直すときは、カテゴリの推定だけをやり直す）。
fun ShoppingItemDraft.rename(name: String, memo: ShoppingMemoData = ShoppingMemoData()): ShoppingItemDraft {
    val memory = memo.findItemMemory(name)
    val latest = listRememberedChoices(name, memo).firstOrNull()
    // 換算は、食材ごとに違うので、名前が変わったら外す。
    val renamed = copy(name = name, inventoryConversion = null)
    val amountFilled = when {
        isAmountChosen -> renamed
        latest != null -> renamed.withAmount(latest)
        else -> renamed.copy(quantityText = "1", unitLabel = "")
    }

    return amountFilled.copy(
        categoryId = when {
            isCategoryManual -> categoryId
            memory != null -> memory.categoryId
            else -> inferItemCategory(name)
        },
        storeId = if (isStoreChosen) storeId else memo.defaultStoreId(name) ?: carriedStoreId,
    )
}

fun ShoppingItemDraft.withQuantity(text: String): ShoppingItemDraft = copy(quantityText = text, isAmountChosen = true)

fun ShoppingItemDraft.withUnit(unit: String): ShoppingItemDraft =
    copy(unitLabel = unit, inventoryConversion = null, isAmountChosen = true)

fun ShoppingItemDraft.withChoice(choice: ShoppingAmountChoice): ShoppingItemDraft = withAmount(choice).copy(isAmountChosen = true)

private fun ShoppingItemDraft.withAmount(choice: ShoppingAmountChoice): ShoppingItemDraft =
    copy(
        quantityText = formatQuantity(choice.quantity, grouping = false),
        unitLabel = choice.unitLabel.orEmpty(),
        inventoryConversion = choice.inventoryConversion,
    )

fun ShoppingItemDraft.withCategory(categoryId: String?): ShoppingItemDraft =
    copy(categoryId = categoryId, isCategoryManual = true)

fun ShoppingItemDraft.withStore(storeId: String?): ShoppingItemDraft =
    copy(storeId = storeId, carriedStoreId = storeId, isStoreChosen = true)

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
// 在庫への換算：チップで決めたもの → 名前と単位が同じなら今の換算 → 食材と単位からの推定（決められなければ null。買ったときに決める）。
internal fun ShoppingItemDraft.applyTo(item: ShoppingItem, now: String): ShoppingItem {
    val nextName = name.trim()
    val nextUnit = unitLabel.trim().ifEmpty { null }
    val keptConversion = item.inventoryConversion.takeIf { nextName == item.name && nextUnit == item.unitLabel }

    return item.copy(
        name = nextName,
        quantity = parseQuantityInput(quantityText) ?: item.quantity,
        unitLabel = nextUnit,
        inventoryConversion = inventoryConversion ?: keptConversion ?: inferInventoryConversion(nextName, nextUnit),
        categoryId = categoryId,
        categoryAssignment = when {
            categoryId == null -> null
            isCategoryManual -> CategoryAssignment.Manual
            else -> CategoryAssignment.Automatic
        },
        storeId = storeId,
        updatedAt = now,
    )
}
