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
import app.recipion.shared.shopping.ShoppingItemDraft
import app.recipion.shared.shopping.ShoppingItemEdit
import app.recipion.shared.shopping.ShoppingItemForm
import app.recipion.shared.shopping.ShoppingStore
import app.recipion.shared.shopping.isChosen
import app.recipion.shared.shopping.isSameUnitChip
import app.recipion.shared.shopping.rename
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingItemEditSheet(
    edit: ShoppingItemEdit,
    onChange: (DraftChange) -> Unit,
    stores: List<ShoppingStore>,
    saveStore: SaveStore,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = edit.form.draft.name,
                onValueChange = { name -> onChange { it.rename(name) } },
                label = { Text("商品名") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            ShoppingItemDetailFields(edit.form, onChange, stores, saveStore)

            edit.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text("やめる") }
                Button(onClick = onSave) { Text("保存") }
            }
        }
    }
}
