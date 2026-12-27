package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.InventoryRegistrationDraft
import app.recipion.shared.inventory.InventoryRegistrationSheet
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.inventory.trackingModeOptions

// 在庫に追加するシート。続けて追加できるよう、追加しても閉じない。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryRegistrationSheet(sheet: InventoryRegistrationSheet, canRegister: Boolean, viewModel: InventoryViewModel) {
    val draft = sheet.draft
    val nameFocus = remember { FocusRequester() }

    // 追加できたら、続けて次の食材名を打てるようにする。
    LaunchedEffect(sheet.added.size) { if (sheet.added.isNotEmpty()) nameFocus.requestFocus() }

    ModalBottomSheet(
        onDismissRequest = viewModel::closeRegistration,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("在庫に追加", style = MaterialTheme.typography.titleMedium)

            if (!canRegister) Text("在庫を読み込めていないため、いまは追加できません。")

            IngredientNameField(
                name = draft.name,
                onNameChange = viewModel::renameRegistration,
                label = "食材名",
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )

            if (!draft.isPresence) QuantityFields(draft, viewModel)

            // 在庫にある食材のカテゴリは、変えない。
            if (!draft.isInStock) {
                CategoryPicker(
                    categoryId = draft.categoryId,
                    isAutomatic = draft.isCategoryAutomatic,
                    onSelect = { id -> viewModel.changeRegistrationDraft { it.withCategory(id) } },
                )
            }

            LabeledChips("数え方") {
                trackingModeOptions.forEach { (mode, label) ->
                    FilterChip(
                        selected = draft.trackingMode == mode,
                        onClick = { viewModel.changeRegistrationDraft { it.withTrackingMode(mode) } },
                        label = { Text(label) },
                    )
                }
            }

            sheet.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (sheet.added.isNotEmpty()) {
                Text(
                    "入れたもの：${sheet.added.joinToString("、")}",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = viewModel::closeRegistration) { Text(if (sheet.added.isEmpty()) "閉じる" else "完了") }
                Button(onClick = viewModel::register, enabled = canRegister && !sheet.isSubmitting) { Text("追加") }
            }
        }
    }
}

@Composable
private fun QuantityFields(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    OutlinedTextField(
        value = draft.quantityText,
        onValueChange = { text -> viewModel.changeRegistrationDraft { it.copy(quantityText = text) } },
        label = { Text("数量（空なら、食材だけを追加）") },
        singleLine = true,
        // 「1/2」も打てるように、数字だけのキーボードにはしない。
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.register() }),
        trailingIcon = { UnitMenu(draft, viewModel) },
        modifier = Modifier.fillMaxWidth(),
    )

    if (draft.presets.isNotEmpty()) {
        LabeledChips("よく使う数量") {
            draft.presets.forEach { preset ->
                AssistChip(
                    onClick = { viewModel.changeRegistrationDraft { it.copy(quantityText = preset.text) } },
                    label = { Text(preset.label) },
                )
            }
        }
    }

    if (draft.isCustomUnit) {
        OutlinedTextField(
            value = draft.customUnitLabel,
            onValueChange = { text -> viewModel.changeRegistrationDraft { it.withCustomUnit(text) } },
            label = { Text("単位の呼び名（箱、切れなど）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (draft.isInStock) {
        Text("在庫にあるので、単位は${draft.unit.stock.label}のままです。", style = MaterialTheme.typography.bodySmall)
    }
}

// 数量の単位。選べるものが1つなら、文字だけを出す。
@Composable
private fun UnitMenu(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val current = draft.unit.inputLabel

    if (draft.unitOptions.size == 1) {
        Text(current, modifier = Modifier.padding(end = 16.dp))
        return
    }

    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "単位を選ぶ（いまは$current）" },
        ) { Text("$current ▾") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            draft.unitOptions.forEach { unit ->
                DropdownMenuItem(
                    text = { Text(unit.inputLabel) },
                    onClick = {
                        expanded = false
                        viewModel.chooseRegistrationUnit(unit)
                    },
                )
            }
            if (draft.allowsCustomUnit) {
                DropdownMenuItem(
                    text = { Text("その他") },
                    onClick = {
                        expanded = false
                        viewModel.changeRegistrationDraft { it.withCustomUnit() }
                    },
                )
            }
        }
    }
}

@Composable
private fun LabeledChips(label: String, chips: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = chips,
        )
    }
}
