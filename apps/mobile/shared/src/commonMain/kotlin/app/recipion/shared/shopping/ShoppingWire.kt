package app.recipion.shared.shopping

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import app.recipion.shared.api.gen.InventoryConversion as WireInventoryConversion
import app.recipion.shared.api.gen.InventoryTrackingMode as WireInventoryTrackingMode
import app.recipion.shared.api.gen.ItemCategoryId as WireItemCategoryId
import app.recipion.shared.api.gen.ShoppingBranch as WireShoppingBranch
import app.recipion.shared.api.gen.ShoppingConversionMemory as WireShoppingConversionMemory
import app.recipion.shared.api.gen.ShoppingItem as WireShoppingItem
import app.recipion.shared.api.gen.ShoppingItemMemory as WireShoppingItemMemory
import app.recipion.shared.api.gen.ShoppingStore as WireShoppingStore
import app.recipion.shared.api.gen.ShoppingStoreDefault as WireShoppingStoreDefault

// サーバーとやりとりする行の中身と、端末の domain の型の変換。
// 通信の形（Wire〜）は、サーバーの API の契約から作った型。サーバーの形が変われば、ここがコンパイルで落ちる。
// 端末の保存（Room）は domain の型の形のままなので、サーバーの変更に引きずられない。

// 中身を、サーバーの形として種類ごとに読み、domain の型にする。形が違うか、行の ID と中身の ID が食い違えば、例外。
fun decodeWireShoppingRecordData(kind: ShoppingRecordKind, id: String, data: JsonObject): ShoppingRecordData {
    val decoded = when (kind) {
        ShoppingRecordKind.Item -> shoppingJson.decodeFromJsonElement(WireShoppingItem.serializer(), data).toDomain()
        ShoppingRecordKind.Store -> shoppingJson.decodeFromJsonElement(WireShoppingStore.serializer(), data).toDomain()
        ShoppingRecordKind.Branch -> shoppingJson.decodeFromJsonElement(WireShoppingBranch.serializer(), data).toDomain()
        ShoppingRecordKind.StoreDefault ->
            shoppingJson.decodeFromJsonElement(WireShoppingStoreDefault.serializer(), data).toDomain()
        ShoppingRecordKind.ConversionMemory ->
            shoppingJson.decodeFromJsonElement(WireShoppingConversionMemory.serializer(), data).toDomain()
        ShoppingRecordKind.ItemMemory ->
            shoppingJson.decodeFromJsonElement(WireShoppingItemMemory.serializer(), data).toDomain()
    }

    require(decoded.recordId == id) { "同期する行の ID が、中身と合いません" }

    return decoded
}

// domain の中身を、サーバーの形の JSON にする。
fun encodeWireShoppingRecordData(data: ShoppingRecordData): JsonObject =
    when (data) {
        is ShoppingItem -> shoppingJson.encodeToJsonElement(WireShoppingItem.serializer(), data.toWire())
        is ShoppingStore -> shoppingJson.encodeToJsonElement(WireShoppingStore.serializer(), data.toWire())
        is ShoppingBranch -> shoppingJson.encodeToJsonElement(WireShoppingBranch.serializer(), data.toWire())
        is ShoppingStoreDefault -> shoppingJson.encodeToJsonElement(WireShoppingStoreDefault.serializer(), data.toWire())
        is ShoppingConversionMemory ->
            shoppingJson.encodeToJsonElement(WireShoppingConversionMemory.serializer(), data.toWire())
        is ShoppingItemMemory -> shoppingJson.encodeToJsonElement(WireShoppingItemMemory.serializer(), data.toWire())
    }.jsonObject

// --- 6種類の中身 ---

private fun WireShoppingItem.toDomain() = ShoppingItem(
    id = id,
    name = name,
    quantity = quantity,
    unitLabel = unitLabel,
    inventoryConversion = inventoryConversion?.toDomain(),
    categoryId = categoryId?.value,
    categoryAssignment = categoryAssignment?.toDomain(),
    storeId = storeId,
    branchId = branchId,
    branchSide = branchSide?.toDomain(),
    status = status.toDomain(),
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun ShoppingItem.toWire() = WireShoppingItem(
    id = id,
    name = name,
    quantity = quantity,
    unitLabel = unitLabel,
    inventoryConversion = inventoryConversion?.toWire(),
    categoryId = categoryId?.let(::wireItemCategoryIdOf),
    categoryAssignment = categoryAssignment?.toWireItemAssignment(),
    storeId = storeId,
    branchId = branchId,
    branchSide = branchSide?.toWire(),
    status = status.toWire(),
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun WireShoppingStore.toDomain() = ShoppingStore(id = id, name = name, sortOrder = sortOrder, createdAt = createdAt)

private fun ShoppingStore.toWire() = WireShoppingStore(id = id, name = name, sortOrder = sortOrder, createdAt = createdAt)

private fun WireShoppingBranch.toDomain() = ShoppingBranch(
    id = id,
    condition = condition,
    thenLabel = thenLabel,
    elseLabel = elseLabel,
    sortOrder = sortOrder,
    createdAt = createdAt,
)

private fun ShoppingBranch.toWire() = WireShoppingBranch(
    id = id,
    condition = condition,
    thenLabel = thenLabel,
    elseLabel = elseLabel,
    sortOrder = sortOrder,
    createdAt = createdAt,
)

private fun WireShoppingStoreDefault.toDomain() = ShoppingStoreDefault(nameKey = nameKey, storeId = storeId)

private fun ShoppingStoreDefault.toWire() = WireShoppingStoreDefault(nameKey = nameKey, storeId = storeId)

private fun WireShoppingConversionMemory.toDomain() = ShoppingConversionMemory(
    key = key,
    nameKey = nameKey,
    unitLabel = unitLabel,
    inventoryConversion = inventoryConversion.toDomain(),
    quantity = quantity,
    usedAt = usedAt,
)

private fun ShoppingConversionMemory.toWire() = WireShoppingConversionMemory(
    key = key,
    nameKey = nameKey,
    unitLabel = unitLabel,
    inventoryConversion = inventoryConversion.toWire(),
    quantity = quantity,
    usedAt = usedAt,
)

private fun WireShoppingItemMemory.toDomain() = ShoppingItemMemory(
    nameKey = nameKey,
    quantity = quantity,
    unitLabel = unitLabel,
    categoryId = categoryId?.value,
    categoryAssignment = categoryAssignment?.toDomain(),
    usedAt = usedAt,
)

private fun ShoppingItemMemory.toWire() = WireShoppingItemMemory(
    nameKey = nameKey,
    quantity = quantity,
    unitLabel = unitLabel,
    categoryId = categoryId?.let(::wireItemCategoryIdOf),
    categoryAssignment = categoryAssignment?.toWireMemoryAssignment(),
    usedAt = usedAt,
)

// --- 中身の部品 ---

private fun WireInventoryConversion.toDomain() = InventoryConversion(
    inputUnitCode = inputUnitCode,
    stockUnitCode = when (stockUnitCode) {
        WireInventoryConversion.StockUnitCode.COUNT -> StockUnitCode.Count
        WireInventoryConversion.StockUnitCode.G -> StockUnitCode.Gram
        WireInventoryConversion.StockUnitCode.ML -> StockUnitCode.Milliliter
    },
    stockUnitLabel = stockUnitLabel,
    stockQuantityPerInputUnit = stockQuantityPerInputUnit,
    trackingMode = when (trackingMode) {
        WireInventoryTrackingMode.EXACT -> InventoryTrackingMode.Exact
        WireInventoryTrackingMode.ESTIMATED -> InventoryTrackingMode.Estimated
        WireInventoryTrackingMode.PRESENCE -> InventoryTrackingMode.Presence
    },
    isApproximate = isApproximate,
)

private fun InventoryConversion.toWire() = WireInventoryConversion(
    inputUnitCode = inputUnitCode,
    stockUnitCode = when (stockUnitCode) {
        StockUnitCode.Count -> WireInventoryConversion.StockUnitCode.COUNT
        StockUnitCode.Gram -> WireInventoryConversion.StockUnitCode.G
        StockUnitCode.Milliliter -> WireInventoryConversion.StockUnitCode.ML
    },
    stockUnitLabel = stockUnitLabel,
    stockQuantityPerInputUnit = stockQuantityPerInputUnit,
    trackingMode = when (trackingMode) {
        InventoryTrackingMode.Exact -> WireInventoryTrackingMode.EXACT
        InventoryTrackingMode.Estimated -> WireInventoryTrackingMode.ESTIMATED
        InventoryTrackingMode.Presence -> WireInventoryTrackingMode.PRESENCE
    },
    isApproximate = isApproximate,
)

// domain のカテゴリは文字列のまま持つ。サーバーが受け付けない値は、送る前に断る。
private fun wireItemCategoryIdOf(id: String): WireItemCategoryId =
    requireNotNull(WireItemCategoryId.entries.firstOrNull { it.value == id }) { "カテゴリが正しくありません：$id" }

// 生成器は、欄ごとに別の enum を作る（項目といつもの買い方で、同じ値の enum が2つある）。
private fun WireShoppingItem.CategoryAssignment.toDomain() = when (this) {
    WireShoppingItem.CategoryAssignment.AUTOMATIC -> CategoryAssignment.Automatic
    WireShoppingItem.CategoryAssignment.MANUAL -> CategoryAssignment.Manual
}

private fun CategoryAssignment.toWireItemAssignment() = when (this) {
    CategoryAssignment.Automatic -> WireShoppingItem.CategoryAssignment.AUTOMATIC
    CategoryAssignment.Manual -> WireShoppingItem.CategoryAssignment.MANUAL
}

private fun WireShoppingItemMemory.CategoryAssignment.toDomain() = when (this) {
    WireShoppingItemMemory.CategoryAssignment.AUTOMATIC -> CategoryAssignment.Automatic
    WireShoppingItemMemory.CategoryAssignment.MANUAL -> CategoryAssignment.Manual
}

private fun CategoryAssignment.toWireMemoryAssignment() = when (this) {
    CategoryAssignment.Automatic -> WireShoppingItemMemory.CategoryAssignment.AUTOMATIC
    CategoryAssignment.Manual -> WireShoppingItemMemory.CategoryAssignment.MANUAL
}

private fun WireShoppingItem.BranchSide.toDomain() = when (this) {
    WireShoppingItem.BranchSide.CONDITION -> BranchSide.Condition
    WireShoppingItem.BranchSide.THEN -> BranchSide.Then
    WireShoppingItem.BranchSide.ELSE -> BranchSide.Else
}

private fun BranchSide.toWire() = when (this) {
    BranchSide.Condition -> WireShoppingItem.BranchSide.CONDITION
    BranchSide.Then -> WireShoppingItem.BranchSide.THEN
    BranchSide.Else -> WireShoppingItem.BranchSide.ELSE
}

private fun WireShoppingItem.Status.toDomain() = when (this) {
    WireShoppingItem.Status.PENDING -> ShoppingItemStatus.Pending
    WireShoppingItem.Status.CHECKED -> ShoppingItemStatus.Checked
    WireShoppingItem.Status.PURCHASED -> ShoppingItemStatus.Purchased
}

private fun ShoppingItemStatus.toWire() = when (this) {
    ShoppingItemStatus.Pending -> WireShoppingItem.Status.PENDING
    ShoppingItemStatus.Checked -> WireShoppingItem.Status.CHECKED
    ShoppingItemStatus.Purchased -> WireShoppingItem.Status.PURCHASED
}
