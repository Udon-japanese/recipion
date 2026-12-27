package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.InventoryItemForm
import app.recipion.shared.inventory.InventoryPanel
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.inventory.categoryForm
import app.recipion.shared.inventory.label
import app.recipion.shared.inventory.renameForm
import app.recipion.shared.inventory.trackingForm
import app.recipion.shared.inventory.trackingModeOptions
import app.recipion.shared.inventory.unitForm

// 食材のパネルの「︙」：めったに使わない操作。
@Composable
internal fun InventoryItemMenu(panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var isDeleting by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun Item(label: String, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label) },
        onClick = {
            expanded = false
            onClick()
        },
    )

    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = !isReadOnly && !panel.isRunning,
            modifier = Modifier.semantics { contentDescription = "${panel.title}のその他" },
        ) { Text("︙") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Item("名前を変更") { viewModel.showItemForm(panel.item.renameForm()) }
            Item("カテゴリを変える") { viewModel.showItemForm(panel.item.categoryForm()) }
            // 数えない食材には、単位がない。
            if (!panel.isPresence) Item("単位を変える") { viewModel.showItemForm(panel.item.unitForm()) }
            Item("数え方を変える") { viewModel.showItemForm(panel.item.trackingForm()) }
            Item("削除") { isDeleting = true }
        }
    }

    if (isDeleting) {
        AlertDialog(
            onDismissRequest = { isDeleting = false },
            title = { Text("在庫から削除しますか") },
            text = { Text("「${panel.title}」を在庫から削除します。内訳と履歴も消えます。よろしいですか。") },
            dismissButton = { TextButton(onClick = { isDeleting = false }) { Text("やめる") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        isDeleting = false
                        viewModel.deleteItem()
                    },
                ) { Text("削除する") }
            },
        )
    }
}

@Composable
internal fun InventoryItemFormFields(form: InventoryItemForm, panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    when (form) {
        is InventoryItemForm.Rename -> RenameFields(form, panel, viewModel)
        is InventoryItemForm.Category -> CategoryPicker(
            categoryId = form.categoryId,
            isAutomatic = false,
            onSelect = { viewModel.showItemForm(form.copy(categoryId = it)) },
        )
        is InventoryItemForm.Tracking -> TrackingFields(form, panel, viewModel)
        is InventoryItemForm.ChangeUnit -> UnitFields(form, viewModel)
        is InventoryItemForm.EditLot -> LotFields(form, panel, isReadOnly, viewModel)
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        TextButton(onClick = { viewModel.showItemForm(null) }) { Text("やめる") }
        Button(onClick = viewModel::submitItemForm, enabled = !isReadOnly && !panel.isRunning) {
            Text(
                when (form) {
                    is InventoryItemForm.Rename -> if (form.text.isBlank()) "元の名前に戻す" else "この名前にする"
                    is InventoryItemForm.Category -> "このカテゴリにする"
                    is InventoryItemForm.Tracking -> "この数え方にする"
                    is InventoryItemForm.ChangeUnit -> "この単位にする"
                    is InventoryItemForm.EditLot -> "保存"
                },
            )
        }
    }
}

@Composable
private fun RenameFields(form: InventoryItemForm.Rename, panel: InventoryPanel, viewModel: InventoryViewModel) {
    OutlinedTextField(
        value = form.text,
        onValueChange = { viewModel.showItemForm(form.copy(text = it)) },
        label = { Text("在庫の一覧に出す名前") },
        placeholder = { Text(panel.item.name) },
        supportingText = { Text("${panel.item.name}のまま、レシピとの照合に使います") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.submitItemForm() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TrackingFields(form: InventoryItemForm.Tracking, panel: InventoryPanel, viewModel: InventoryViewModel) {
    LabeledChips("数え方") {
        trackingModeOptions.forEach { (mode, label) ->
            FilterChip(
                selected = form.mode == mode,
                onClick = { viewModel.showItemForm(form.copy(mode = mode)) },
                label = { Text(label) },
            )
        }
    }
    Text(form.hint, style = MaterialTheme.typography.bodySmall)

    if (form.asksQuantity(panel.item)) {
        OutlinedTextField(
            value = form.quantityText,
            onValueChange = { viewModel.showItemForm(form.copy(quantityText = it)) },
            label = { Text("いまの量（空なら、なし）") },
            suffix = { Text(panel.item.stockUnitLabel) },
            singleLine = true,
            // 「1/2」も打てるように、数字だけのキーボードにはしない。
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { viewModel.submitItemForm() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun UnitFields(form: InventoryItemForm.ChangeUnit, viewModel: InventoryViewModel) {
    if (form.options.isEmpty() && !form.allowsCustom) {
        Text("ほかに選べる単位がありません。")
        return
    }

    LabeledChips("新しい単位") {
        form.options.forEach { unit ->
            FilterChip(
                selected = form.chosen == unit,
                onClick = { viewModel.showItemForm(form.choose(unit)) },
                label = { Text(unit.label) },
            )
        }
        if (form.allowsCustom) {
            FilterChip(
                selected = form.chosen == null,
                onClick = { viewModel.showItemForm(form.choose(null)) },
                label = { Text(OTHER_UNIT) },
            )
        }
    }

    if (form.chosen == null) {
        OutlinedTextField(
            value = form.customLabel,
            onValueChange = { viewModel.showItemForm(form.copy(customLabel = it)) },
            label = { Text("単位の呼び名（箱、切れなど）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (form.item.lots.isNotEmpty()) {
        Text(
            if (form.hasEstimate) "換算した目安が入っています。違えば直してください。" else "この単位には換算できないので、入れた分ごとの量を入れてください。",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    form.item.lots.forEach { lot ->
        OutlinedTextField(
            value = form.quantities[lot.id].orEmpty(),
            onValueChange = { viewModel.showItemForm(form.withQuantity(lot.id, it)) },
            label = { Text(lot.label) },
            suffix = { form.unit?.let { Text(it.label) } },
            singleLine = true,
            // 「1/2」も打てるように、数字だけのキーボードにはしない。
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
