package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.itemcategory.itemCategories
import app.recipion.shared.shopping.ShoppingBranchFields
import app.recipion.shared.shopping.ShoppingItemDraft
import app.recipion.shared.shopping.ShoppingItemForm
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.ShoppingSheet
import app.recipion.shared.shopping.ShoppingSheetTarget
import app.recipion.shared.shopping.ShoppingStore
import app.recipion.shared.shopping.isChosen
import app.recipion.shared.shopping.isSameUnitChip
import app.recipion.shared.shopping.unitAfterChip
import app.recipion.shared.shopping.withCategory
import app.recipion.shared.shopping.withChoice
import app.recipion.shared.shopping.withQuantity
import app.recipion.shared.shopping.withStore
import app.recipion.shared.shopping.withUnit

private typealias DraftChange = (ShoppingItemDraft) -> ShoppingItemDraft

// 数量・単位・よく使う単位・買う店・カテゴリの欄（足す・直すで共通）。
@Composable
fun ShoppingItemDetailFields(
    form: ShoppingItemForm,
    onChange: (DraftChange) -> Unit,
    stores: List<ShoppingStore>,
    saveStore: SaveStore,
) {
    val draft = form.draft

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 「1/2」「1と1/2」も打てるように、数字だけのキーボードにはしない。
            OutlinedTextField(
                value = draft.quantityText,
                onValueChange = { text -> onChange { it.withQuantity(text) } },
                label = { Text("数量") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.unitLabel,
                onValueChange = { text -> onChange { it.withUnit(text) } },
                label = { Text("単位") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
        }

        // 前の買い方・よく使う数量。
        if (form.amountChoices.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                form.amountChoices.forEach { choice ->
                    FilterChip(
                        selected = draft.isChosen(choice),
                        onClick = { onChange { it.withChoice(choice) } },
                        label = { Text(choice.label) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            form.unitChips.forEach { chip ->
                val selected = isSameUnitChip(draft.unitLabel, chip)

                FilterChip(
                    selected = selected,
                    onClick = { onChange { it.withUnit(unitAfterChip(it.unitLabel, chip)) } },
                    label = { Text(if (selected) draft.unitLabel.trim() else chip) },
                )
            }
        }

        StoreChips(stores, draft.storeId, onSelect = { id -> onChange { it.withStore(id) } }, saveStore = saveStore)

        CategoryPicker(
            categoryId = draft.categoryId,
            isAutomatic = draft.categoryId != null && !draft.isCategoryManual,
            onSelect = { id -> onChange { it.withCategory(id) } },
        )
    }
}

@Composable
private fun CategoryPicker(categoryId: String?, isAutomatic: Boolean, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = itemCategories.find { it.id == categoryId }?.label ?: "なし"

    Box {
        TextButton(onClick = { expanded = true }) { Text("カテゴリ：$label${if (isAutomatic) "（自動）" else ""}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null to "なし") + itemCategories.map { it.id to it.label }).forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    },
                )
            }
        }
    }
}

// 項目を直す・条件つきのメモに足す・条件つきのメモを作る（直す）シート。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingFormSheet(sheet: ShoppingSheet, stores: List<ShoppingStore>, viewModel: ShoppingMemoViewModel) {
    val isAdding = sheet.target is ShoppingSheetTarget.AddToBranch

    ModalBottomSheet(
        onDismissRequest = viewModel::closeSheet,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                when (sheet.target) {
                    is ShoppingSheetTarget.EditItem -> "編集"
                    is ShoppingSheetTarget.AddToBranch -> "条件つきのメモに足す"
                    ShoppingSheetTarget.CreateBranch -> "条件つきのメモを作る"
                    is ShoppingSheetTarget.EditBranch -> "条件を直す"
                },
                style = MaterialTheme.typography.titleMedium,
            )

            IngredientNameField(
                name = sheet.form.draft.name,
                onNameChange = viewModel::renameSheetDraft,
                label = if (sheet.branchFields == null) "商品名" else "条件の材料",
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth(),
            )

            ShoppingItemDetailFields(sheet.form, viewModel::changeSheetDraft, stores, viewModel::saveStore)

            sheet.branchFields?.let { BranchFields(it, viewModel::changeBranchFields) }

            sheet.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = viewModel::closeSheet) { Text(if (isAdding) "閉じる" else "やめる") }
                Button(onClick = viewModel::saveSheet) {
                    Text(
                        when (sheet.target) {
                            is ShoppingSheetTarget.AddToBranch -> "足す"
                            ShoppingSheetTarget.CreateBranch -> "作る"
                            else -> "保存"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BranchFields(fields: ShoppingBranchFields, onChange: (ShoppingBranchFields) -> Unit) {
    @Composable
    fun Field(label: String, value: String, change: (String) -> ShoppingBranchFields) {
        OutlinedTextField(
            value = value,
            onValueChange = { onChange(change(it)) },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    Field("どんな時に（例：売っていたら、安ければ）", fields.condition) { fields.copy(condition = it) }
    Field("そうなら（呼び名。省略できます）", fields.thenLabel) { fields.copy(thenLabel = it) }
    Field("そうでなければ（呼び名。省略できます）", fields.elseLabel) { fields.copy(elseLabel = it) }
}
